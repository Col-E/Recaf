package software.coley.recaf.services.config;

import jakarta.annotation.Nonnull;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.coley.observables.ObservableBoolean;
import software.coley.observables.ObservableCollection;
import software.coley.observables.ObservableInteger;
import software.coley.observables.ObservableString;
import software.coley.recaf.behavior.PriorityKeys;
import software.coley.recaf.config.BasicCollectionConfigValue;
import software.coley.recaf.config.BasicConfigContainer;
import software.coley.recaf.config.BasicConfigValue;
import software.coley.recaf.config.ConfigContainer;
import software.coley.recaf.config.ConfigGroups;
import software.coley.recaf.config.RestoreAwareConfigContainer;
import software.coley.recaf.services.file.RecafDirectoriesConfig;
import software.coley.recaf.services.json.GsonProvider;
import software.coley.recaf.services.json.GsonProviderConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ConfigManager}.
 */
class ConfigManagerTest {
	@TempDir
	Path tempDir;
	Path configDir;
	ConfigManagerConfig managerConfig;
	ConfigManager manager;
	TestContainer container;

	@BeforeEach
	void setup() throws IOException {
		configDir = tempDir.resolve("config");
		Files.createDirectories(configDir);

		managerConfig = new ConfigManagerConfig();
		manager = createManager(List.of());
		container = new TestContainer("test-a");
		manager.registerContainer(container);
	}

	@Test
	void constructorRegistersInjectedContainers() {
		// All containers provided by CDI should be tracked right away.
		TestContainer first = new TestContainer("first");
		TestContainer second = new TestContainer("second");
		ConfigManager injected = createManager(List.of(first, second));
		assertThat(injected.getContainers()).containsExactlyInAnyOrder(first, second);
	}

	@Test
	void registerAndUnregisterNotifyListeners() {
		List<String> events = new ArrayList<>();
		manager.addManagedConfigListener(new RecordingListener(events, 0));

		// Registering should notify. A duplicate ID is rejected without notifying again.
		TestContainer other = new TestContainer("test-b");
		manager.registerContainer(other);
		assertThat(events).containsExactly("register:test-b");
		assertThatThrownBy(() -> manager.registerContainer(new TestContainer("test-b")))
				.isInstanceOf(IllegalStateException.class);
		assertThat(events).hasSize(1);

		// Unregistering should notify, but only when the container was actually registered.
		manager.unregisterContainer(other);
		manager.unregisterContainer(other);
		assertThat(events).containsExactly("register:test-b", "unregister:test-b");
		assertThat(manager.getContainers()).containsExactly(container);
	}

	@Test
	void listenersAreOrderedByPriorityAndRemovable() {
		List<String> events = new ArrayList<>();
		RecordingListener late = new RecordingListener(events, PriorityKeys.DEFAULT + 10);
		RecordingListener early = new RecordingListener(events, PriorityKeys.DEFAULT - 10);
		manager.addManagedConfigListener(late);
		manager.addManagedConfigListener(early);
		manager.registerContainer(new TestContainer("test-b"));

		// Lower priority values (negative) run first, regardless of add order.
		assertThat(events).containsExactly("register:test-b:" + early.getPriority(), "register:test-b:" + late.getPriority());

		// Removed listeners are no longer notified. Removing twice reports the second as a no-op.
		assertThat(manager.removeManagedConfigListener(early)).isTrue();
		assertThat(manager.removeManagedConfigListener(early)).isFalse();
		events.clear();
		manager.registerContainer(new TestContainer("test-c"));
		assertThat(events).containsExactly("register:test-c:" + late.getPriority());
	}

	@Test
	void throwingListenerDoesNotBreakRegistrationOrOtherListeners() {
		// A listener that throws an exception should not prevent the container from being tracked,
		// nor stop other listeners from hearing about it.
		List<String> events = new ArrayList<>();
		manager.addManagedConfigListener(new ManagedConfigListenerAdapter() {
			@Override
			public void onRegister(@Nonnull ConfigContainer container) {
				throw new IllegalStateException("boom");
			}

			@Override
			public int getPriority() {
				return PriorityKeys.DEFAULT - 1;
			}
		});
		manager.addManagedConfigListener(new RecordingListener(events, PriorityKeys.DEFAULT));

		TestContainer other = new TestContainer("test-b");
		manager.registerContainer(other);

		assertThat(manager.getContainers()).contains(other);
		assertThat(events).hasSize(1);
	}

	@Test
	void saveThenLoadRoundTripsAllValueKinds() {
		container.name.setValue("hello");
		container.count.setValue(42);
		container.flag.setValue(true);
		container.tags.setValue(new ArrayList<>(List.of("a", "b")));
		container.ids.setValue(new ArrayList<>(List.of(1, 2)));
		manager.save();

		// Change everything, then load should restore what was saved.
		container.name.setValue("changed");
		container.count.setValue(-1);
		container.flag.setValue(false);
		container.tags.setValue(new ArrayList<>());
		container.ids.setValue(new ArrayList<>());
		manager.load();
		assertThat(container.name.getValue()).isEqualTo("hello");
		assertThat(container.count.getValue()).isEqualTo(42);
		assertThat(container.flag.getValue()).isTrue();
		assertThat(container.tags.getValue()).containsExactly("a", "b");

		// Items must be read as the declared item type, not gson's default of 'Double' for numbers.
		assertThat(container.ids.getValue()).containsExactly(1, 2);
		assertThat(container.restored).isEqualTo(1);
		assertThat(container.noRestore).isZero();
	}

	@Test
	void saveSkipsContainersWithoutValues() {
		// Nothing to model, so no file should be created.
		BasicConfigContainer empty = new BasicConfigContainer(ConfigGroups.SERVICE, "empty");
		manager.registerContainer(empty);
		manager.save();
		assertThat(containerFile(empty)).doesNotExist();
		assertThat(containerFile(container)).exists();
	}

	@Test
	void loadWithoutFileNotifiesNoRestore() {
		manager.load();
		assertThat(container.noRestore).isEqualTo(1);
		assertThat(container.restored).isZero();
		assertThat(container.name.getValue()).isEqualTo("default");
	}

	@Test
	void loadLeavesValuesMissingFromFileUntouched() throws IOException {
		writeContainerFile(container, "{\"count\": 5}");

		// Change some value, but one that is not in the persisted file.
		container.name.setValue("keep");

		// After loading, the count should be restored, but the name field which we modified
		// should remain as-is since it wasn't in the file we loaded.
		manager.load();
		assertThat(container.count.getValue()).isEqualTo(5);
		assertThat(container.name.getValue()).isEqualTo("keep");
		assertThat(container.restored).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"not json at all {",
			"",
			"null"
	})
	void loadSkipsContainerWithUnparsableFile(String content) throws IOException {
		writeContainerFile(container, content);

		// Junk in one config file should not prevent other configs from being loaded.
		manager.load();
		assertThat(container.name.getValue()).isEqualTo("default");
		assertThat(container.restored).isZero();
		assertThat(container.noRestore).isZero();
	}

	@Test
	void loadSkipsValuesWithMismatchedTypes() throws IOException {
		// Nothing should change from the defaults since all these entries are junk.
		writeContainerFile(container, """
				{
				  "name": 123,
				  "count": "seven",
				  "flag": "yes",
				  "tags": {"a": 1}
				}
				""");
		manager.load();
		assertThat(container.name.getValue()).isEqualTo("default");
		assertThat(container.count.getValue()).isEqualTo(1);
		assertThat(container.flag.getValue()).isFalse();
		assertThat(container.tags.getValue()).isEmpty();
		assertThat(container.restored).isEqualTo(1);

		// Same idea for specifying arrays.
		writeContainerFile(container, "{\"name\": [\"x\"], \"count\": [1], \"flag\": {}}");
		manager.load();
		assertThat(container.name.getValue()).isEqualTo("default");
		assertThat(container.count.getValue()).isEqualTo(1);
		assertThat(container.flag.getValue()).isFalse();
	}

	@Test
	void loadSkipsOnlyTheBadValue() throws IOException {
		writeContainerFile(container, "{\"name\": 123, \"count\": 9, \"tags\": [\"x\"]}");
		manager.load();

		// Unlike the last test, one of the values is valid. Only that gets restored.
		assertThat(container.name.getValue()).isEqualTo("default");
		assertThat(container.count.getValue()).isEqualTo(9);
		assertThat(container.tags.getValue()).containsExactly("x");
	}

	@Test
	void exportThenImportRestoresValuesAndOverwritesFiles() throws IOException {
		// Containers without values don't get persisted, so an export shouldn't include them either.
		manager.registerContainer(new BasicConfigContainer(ConfigGroups.SERVICE, "empty"));
		container.name.setValue("exported");
		Path zip = tempDir.resolve("out/profile.zip");
		manager.exportProfileTo(zip);

		// Parent directories are created, and the entry is named after the container file.
		try (ZipFile zipFile = new ZipFile(zip.toFile())) {
			assertThat(zipFile.stream().map(ZipEntry::getName))
					.containsExactly(container.getGroupAndId() + ".json");
		}

		// Modify state and save, then importing the profile should bring back the previously exported state.
		container.name.setValue("modified");
		manager.save();
		manager.importProfileFrom(zip);
		assertThat(container.name.getValue()).isEqualTo("exported");
		assertThat(Files.readString(containerFile(container))).contains("exported");
	}

	@Test
	void importIgnoresDirectoriesAndUnrecognizedFiles() throws IOException {
		Path zip = tempDir.resolve("mixed.zip");

		Map<String, String> entries = new LinkedHashMap<>();
		entries.put("some-dir/", null);
		entries.put("unrelated.json", "{}");
		entries.put(containerFileName(container), "{\"name\": \"imported\"}");
		writeZip(zip, entries);

		manager.importProfileFrom(zip);
		assertThat(container.name.getValue()).isEqualTo("imported");
		assertThat(configDir.resolve("unrelated.json")).doesNotExist();
	}

	@Test
	void importRejectsProfileWithoutRecognizedFiles() throws IOException {
		// If there is nothing in the zip that can be imported, it throws an exception.
		// Idea is that the user probably gave the wrong file, so we let them know.
		Path zip = tempDir.resolve("unknown.zip");
		writeZip(zip, Map.of("unrelated.json", "{}"));
		assertThatThrownBy(() -> manager.importProfileFrom(zip))
				.isInstanceOf(IOException.class)
				.hasMessageContaining("recognized");
	}

	@ParameterizedTest
	@ValueSource(strings = {"../escape.json", "nested/file.json", "nested\\file.json"})
	void importRejectsNonRootEntries(String entryName) throws IOException {
		// Entries with path separators could write outside the config directory, even if unrecognized.
		Path zip = tempDir.resolve("bad-entry.zip");
		writeZip(zip, Map.of(entryName, "{}"));
		assertThatThrownBy(() -> manager.importProfileFrom(zip))
				.isInstanceOf(IOException.class)
				.hasMessageContaining("non-root");
		assertThat(tempDir.resolve("escape.json")).doesNotExist();
	}

	@Test
	void importIsAllOrNothingWhenAnyFileIsMalformed() throws IOException {
		TestContainer other = new TestContainer("test-b");
		manager.registerContainer(other);
		Path zip = tempDir.resolve("partial.zip");

		Map<String, String> entries = new LinkedHashMap<>();
		entries.put(containerFileName(container), "{\"name\": \"imported\"}");
		entries.put(containerFileName(other), "not json {");
		writeZip(zip, entries);

		// Profiles are checked before loading values, all json config files must be valid.
		assertThatThrownBy(() -> manager.importProfileFrom(zip))
				.isInstanceOf(IOException.class)
				.hasMessageContaining("malformed");
		assertThat(containerFile(container)).doesNotExist();
		assertThat(container.name.getValue()).isEqualTo("default");
	}

	@Test
	void managedProfileLifecycle() throws IOException {
		assertThat(manager.getProfileNames()).isEmpty();
		assertThat(manager.hasProfile("alpha")).isFalse();

		// Names are normalized, so the extension and padding do not create separate profiles.
		manager.exportProfile(" alpha.zip ");
		manager.exportProfile("beta");
		assertThat(manager.hasProfile("alpha")).isTrue();
		assertThat(manager.getProfilePath("alpha")).isEqualTo(manager.getProfileDirectory().resolve("alpha.zip"));
		assertThat(manager.getProfileDirectory()).isEqualTo(configDir.resolve("profiles"));

		// Only profile archives are listed, sorted.
		Files.writeString(manager.getProfileDirectory().resolve("notes.txt"), "ignored");
		Files.createDirectory(manager.getProfileDirectory().resolve("dir.zip"));
		assertThat(manager.getProfileNames()).containsExactly("alpha", "beta");

		// Profiles can be re-imported by name.
		container.name.setValue("stored");
		manager.exportProfile("alpha");
		container.name.setValue("other");
		manager.importProfile("alpha");
		assertThat(container.name.getValue()).isEqualTo("stored");

		// Deleting is idempotent.
		manager.deleteProfile("alpha");
		manager.deleteProfile("alpha");
		assertThat(manager.hasProfile("alpha")).isFalse();
		assertThat(manager.getProfileNames()).containsExactly("beta");
	}

	@Test
	void invalidProfileNamesAreRejectedByPathOperations() {
		assertThatThrownBy(() -> manager.getProfilePath("a/b")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> manager.exportProfile("..")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void ensureActiveProfileKeepsExistingActiveProfile() throws IOException {
		manager.exportProfile("mine");
		managerConfig.getCurrentProfile().setValue("mine");
		assertThat(manager.ensureActiveProfile()).isEqualTo("mine");
		assertThat(managerConfig.getCurrentProfile().getValue()).isEqualTo("mine");
		assertThat(manager.hasProfile(ConfigManager.DEFAULT_PROFILE_NAME)).isFalse();
	}

	@Test
	void ensureActiveProfileCreatesDefaultWhenMissing() throws IOException {
		managerConfig.getCurrentProfile().setValue("gone");
		container.name.setValue("live-state");

		// Missing active profile with no default yet should snapshot the live config into the default.
		assertThat(manager.ensureActiveProfile()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(manager.hasProfile(ConfigManager.DEFAULT_PROFILE_NAME)).isTrue();
		assertThat(managerConfig.getCurrentProfile().getValue()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);

		// The default profile should have been created from the live state, so importing it should restore that state.
		container.name.setValue("changed");
		manager.importProfile(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(container.name.getValue()).isEqualTo("live-state");
	}

	@Test
	void ensureActiveProfileLoadsExistingDefaultWhenActiveMissing() throws IOException {
		container.name.setValue("from-default");
		manager.exportProfile(ConfigManager.DEFAULT_PROFILE_NAME);
		container.name.setValue("live-state");
		managerConfig.getCurrentProfile().setValue("gone");

		// The existing default wins over live state, which gets replaced by it.
		assertThat(manager.ensureActiveProfile()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(container.name.getValue()).isEqualTo("from-default");
		assertThat(managerConfig.getCurrentProfile().getValue()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
	}

	@Test
	void ensureActiveProfileRepairsInvalidConfiguredName() throws IOException {
		manager.exportProfile(ConfigManager.DEFAULT_PROFILE_NAME);
		managerConfig.getCurrentProfile().setValue("bad/name");
		assertThat(manager.ensureActiveProfile()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(managerConfig.getCurrentProfile().getValue()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);

		// Same when the default does not exist yet. It gets created.
		manager.deleteProfile(ConfigManager.DEFAULT_PROFILE_NAME);
		managerConfig.getCurrentProfile().setValue("bad/name");
		assertThat(manager.ensureActiveProfile()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(managerConfig.getCurrentProfile().getValue()).isEqualTo(ConfigManager.DEFAULT_PROFILE_NAME);
		assertThat(manager.hasProfile(ConfigManager.DEFAULT_PROFILE_NAME)).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {"default", "my profile", "a.b", "  padded  ", "UPPER", "name.zip", "ünï"})
	void validProfileNames(String name) {
		assertThat(ConfigManager.isValidProfileName(name)).isTrue();
		assertThat(ConfigManager.normalizeProfileName(name)).isNotBlank();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", ".", "..", "ends.", "a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b", "tab\tname"})
	void invalidProfileNames(String name) {
		assertThat(ConfigManager.isValidProfileName(name)).isFalse();
		assertThatThrownBy(() -> ConfigManager.normalizeProfileName(name))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {".zip", " .zip", ". .zip"})
	void normalizeProfileNameRejectsNamesThatAreOnlyAnExtension(String name) {
		// These pass the raw validity check, but nothing is left once the extension is removed.
		assertThatThrownBy(() -> ConfigManager.normalizeProfileName(name))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void normalizeProfileNameStripsPaddingAndExtension() {
		assertThat(ConfigManager.normalizeProfileName("  foo  ")).isEqualTo("foo");
		assertThat(ConfigManager.normalizeProfileName("foo.zip")).isEqualTo("foo");
		assertThat(ConfigManager.normalizeProfileName("foo.ZIP")).isEqualTo("foo");
		assertThat(ConfigManager.normalizeProfileName(" foo .zip ")).isEqualTo("foo");
	}

	@Test
	void serviceMetadata() {
		assertThat(manager.getServiceId()).isEqualTo(ConfigManager.SERVICE_ID);
		assertThat(manager.getServiceConfig()).isSameAs(managerConfig);
	}

	/**
	 * @param initial
	 * 		List of containers to provide to the manager on creation.
	 *
	 * @return New manager with the given containers.
	 */
	@Nonnull
	@SuppressWarnings("unchecked")
	private ConfigManager createManager(@Nonnull List<ConfigContainer> initial) {
		RecafDirectoriesConfig directories = mock(RecafDirectoriesConfig.class);
		when(directories.getConfigDirectory()).thenReturn(configDir);
		Instance<ConfigContainer> instance = mock(Instance.class);
		when(instance.iterator()).thenAnswer(invocation -> initial.iterator());
		return new ConfigManager(managerConfig, directories, new GsonProvider(new GsonProviderConfig()), instance);
	}

	/**
	 * @param target
	 * 		Container to get the file for.
	 *
	 * @return Path to container's file in the config directory.
	 */
	@Nonnull
	private Path containerFile(@Nonnull ConfigContainer target) {
		return configDir.resolve(containerFileName(target));
	}

	/**
	 * @param target
	 * 		Container to get the file name for.
	 *
	 * @return File name of the container's file in the config directory.
	 */
	@Nonnull
	private static String containerFileName(@Nonnull ConfigContainer target) {
		return target.getGroupAndId() + ".json";
	}

	/**
	 * @param target
	 * 		Container to write.
	 * @param content
	 * 		Content to write to the container's file.
	 *
	 * @throws IOException
	 * 		When the file cannot be written.
	 */
	private void writeContainerFile(@Nonnull ConfigContainer target, @Nonnull String content) throws IOException {
		Files.writeString(containerFile(target), content);
	}

	/**
	 * @param zip
	 * 		Path to write.
	 * @param entries
	 * 		Entry names to contents. Names ending in {@code /} are written as directories <i>(content ignored)</i>.
	 */
	private static void writeZip(@Nonnull Path zip, @Nonnull Map<String, String> entries) throws IOException {
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
			for (Map.Entry<String, String> entry : entries.entrySet()) {
				out.putNextEntry(new ZipEntry(entry.getKey()));
				if (!entry.getKey().endsWith("/"))
					out.write(entry.getValue().getBytes(UTF_8));
				out.closeEntry();
			}
		}
	}

	/**
	 * Container with one value of each kind handled by {@link ConfigManager}, which tracks restore callbacks.
	 */
	private static class TestContainer extends BasicConfigContainer implements RestoreAwareConfigContainer {
		final ObservableString name = new ObservableString("default");
		final ObservableInteger count = new ObservableInteger(1);
		final ObservableBoolean flag = new ObservableBoolean(false);
		final ObservableCollection<String, List<String>> tags = new ObservableCollection<>(ArrayList::new);
		final ObservableCollection<Integer, List<Integer>> ids = new ObservableCollection<>(ArrayList::new);
		int restored;
		int noRestore;

		TestContainer(@Nonnull String id) {
			super(ConfigGroups.SERVICE, id);
			addValue(new BasicConfigValue<>("name", String.class, name));
			addValue(new BasicConfigValue<>("count", Integer.class, count));
			addValue(new BasicConfigValue<>("flag", Boolean.class, flag));
			addValue(new BasicCollectionConfigValue<>("tags", List.class, String.class, tags));
			addValue(new BasicCollectionConfigValue<>("ids", List.class, Integer.class, ids));
		}

		@Override
		public void onRestore() {
			restored++;
		}

		@Override
		public void onNoRestore() {
			noRestore++;
		}
	}

	/**
	 * Listener that does nothing by default.
	 */
	private static class ManagedConfigListenerAdapter implements ManagedConfigListener {
		@Override
		public void onRegister(@Nonnull ConfigContainer container) {}

		@Override
		public void onUnregister(@Nonnull ConfigContainer container) {}
	}

	/**
	 * Listener that records the events it receives, with its priority included on register events.
	 */
	private static class RecordingListener extends ManagedConfigListenerAdapter {
		private final List<String> events;
		private final int priority;

		RecordingListener(@Nonnull List<String> events, int priority) {
			this.events = events;
			this.priority = priority;
		}

		@Override
		public void onRegister(@Nonnull ConfigContainer container) {
			events.add(priority == PriorityKeys.DEFAULT ? "register:" + container.getId()
					: "register:" + container.getId() + ":" + priority);
		}

		@Override
		public void onUnregister(@Nonnull ConfigContainer container) {
			events.add("unregister:" + container.getId());
		}

		@Override
		public int getPriority() {
			return priority;
		}
	}
}
