package software.coley.recaf.services.deobfuscation;

import org.junit.jupiter.api.Test;
import software.coley.recaf.services.deobfuscation.transform.generic.DeadCodeRemovingTransformer;
import software.coley.recaf.services.deobfuscation.transform.generic.IllegalNameMappingTransformer;
import software.coley.recaf.services.transform.JvmTransformResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link IllegalNameMappingTransformer}.
 */
class IllegalNameDeobfuscationTest extends TransformerTestBase {
	@Test
	void multiPassDoesNotMapMemberTwice() {
		// The method name contains a non-ASCII character, which makes it an illegal name that is mapped on the first pass.
		// The dead block gives the second transformer a bytecode change, so the class is visited on the next pass too.
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .method public static caf\u00e9 ()V {
				        code: {
				        A:
				            return
				        B:
				            iconst_0
				            pop
				            return
				        }
				    }
				}
				""";
		assemble(asm, true);
		JvmTransformResult result = assertDoesNotThrow(() -> newApplier(2)
				.transformJvm(List.of(IllegalNameMappingTransformer.class, DeadCodeRemovingTransformer.class)));
		assertTrue(result.getTransformerFailures().isEmpty(), "There were transformation failures");

		// The method should be mapped just once, even though the transformer ran on the second pass as well.
		int methodMappings = result.getMappingsToApply().getMethods().values().stream().mapToInt(List::size).sum();
		assertEquals(1, methodMappings);

		// A duplicate mapping would also conflict when applied.
		assertDoesNotThrow(result::apply);
	}

	@Test
	void contextualWordsAreLegalMemberNames() {
		// These words are only reserved in some positions, so they are valid as field and method names.
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .field public open I
				    .field public var I
				    .method public static sealed ()V {
				        code: {
				        A:
				            return
				        }
				    }
				}
				""";
		assemble(asm, true);
		JvmTransformResult result = assertDoesNotThrow(() -> newApplier().transformJvm(List.of(IllegalNameMappingTransformer.class)));
		assertTrue(result.getMappingsToApply().isEmpty(), "Contextual words should not be mapped as illegal names");
	}
}
