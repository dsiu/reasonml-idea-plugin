package com.reason.comp.rescript;

import com.reason.ide.*;
import com.reason.ide.annotations.*;
import org.junit.*;

public class RescriptOutputAnalyzerTest extends ORBasePlatformTestCase {
    /*
    FAILED: src/InputTest.ast

      Syntax error!                                   unknown -> syntaxError
      C:\bla\bla\src\InputTest.res:1:11-12            syntaxError -> syntaxErrorLocation
                                                      syntaxErrorLocation -> syntaxErrorSourceCode
      1 │ let x = 1 +                                 -
      2 │                                             -
      3 │ start of line...                            -
        │ ...end of line                              -
                                                      syntaxErrorSourceCode -> syntaxErrorMessage
      Did you forget to write an expression here?     -

    FAILED: cannot make progress due to previous errors.
    */
    @Test
    public void test_error_01() {
        String[] lines = new String[]{
                "FAILED: src/InputTest.ast", //
                "", //
                "  Syntax error!", //
                "  C:\\bla\\bla\\src\\InputTest.res:1:11-12", //
                "", //
                "  1 │ let x = 1 +", //
                "", //
                "  Did you forget to write an expression here?", //
                "", //
                "FAILED: cannot make progress due to previous errors.",  //
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();

        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertTrue(outputInfo.isError);
        assertEquals("Did you forget to write an expression here?", outputInfo.message);
        assertEquals(1, outputInfo.lineStart);
        assertEquals(1, outputInfo.lineEnd);
        assertEquals(11, outputInfo.colStart);
        assertEquals(12, outputInfo.colEnd);
    }

    /*
    FAILED: src/InputTest.ast

      Syntax error!
      C:\bla\bla\src\InputTest.res:1:11

      1 │ let x = [1|]

      Did you forget a `,` here?

    FAILED: cannot make progress due to previous errors.
     */
    @Test
    public void test_error_02() {
        String[] lines = new String[]{
                "FAILED: src/InputTest.ast", //
                "", //
                "  Syntax error!", //
                "  C:\\bla\\bla\\src\\InputTest.res:1:11", //
                "", //
                "  1 │ let x = [1|]", //
                "", //
                "  Did you forget a `,` here?", //
                "", //
                "FAILED: cannot make progress due to previous errors.",  //
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();

        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertTrue(outputInfo.isError);
        assertEquals("Did you forget a `,` here?", outputInfo.message);
        assertEquals(1, outputInfo.lineStart);
        assertEquals(1, outputInfo.lineEnd);
        assertEquals(11, outputInfo.colStart);
        assertEquals(12, outputInfo.colEnd);
    }

    /*
File "C:\bla\bla\src\InputTest.res", line 1, characters 9-10:                 unknown -> fileLocation
Error: This expression has type int but an expression was expected of type    fileLocation -> errorMessage
         float                                                                -
FAILED: cannot make progress due to previous errors.                          * -> unknown
     */
    @Test
    public void test_error_03() {
        String[] lines = new String[]{
                "File \"C:\\bla\\bla\\src\\InputTest.res\", line 1, characters 9-10:", //
                "Error: This expression has type int but an expression was expected of type", //
                "         float", //
                "FAILED: cannot make progress due to previous errors.", //
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();

        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertTrue(outputInfo.isError);
        assertEquals("This expression has type int but an expression was expected of type float", outputInfo.message);
        assertEquals(1, outputInfo.lineStart);
        assertEquals(1, outputInfo.lineEnd);
        assertEquals(9, outputInfo.colStart);
        assertEquals(10, outputInfo.colEnd);
    }

    /*
    File "C:\bla\bla\src\InputTest.res", line 2, characters 5-9:          unknown -> fileLocation
    Error (warning 32): unused value make.                                fileLocation -> errorMessage(warning)
    File "C:\bla\bla\src\InputTest.res", line 8, characters 13-17:        errorMessage -> fileLocation
    Error (warning 27): unused variable sss.                              fileLocation -> errorMessage(warning)
    */
    @Test
    public void test_error_04() {
        String[] lines = new String[]{
                "File \"C:\\bla\\bla\\src\\InputTest.res\", line 2, characters 5-9:", //
                "Error (warning 32): unused value make.", //
                "File \"C:\\bla\\bla\\src\\InputTest.res\", line 8, characters 13-17:", //
                "Error (warning 27): unused variable xxx.", //
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();

        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(2, analyzer.getOutputInfo());

        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertFalse(outputInfo.isError);
        assertEquals("unused value make.", outputInfo.message);
        assertEquals(2, outputInfo.lineStart);
        assertEquals(2, outputInfo.lineEnd);
        assertEquals(5, outputInfo.colStart);
        assertEquals(9, outputInfo.colEnd);

        outputInfo = analyzer.getOutputInfo().get(1);
        assertFalse(outputInfo.isError);
        assertEquals("unused variable xxx.", outputInfo.message);
        assertEquals(8, outputInfo.lineStart);
        assertEquals(8, outputInfo.lineEnd);
        assertEquals(13, outputInfo.colStart);
        assertEquals(17, outputInfo.colEnd);
    }

    /*
    File "C:\bla\bla\src\InputTest.res", line 185, characters 8-17:       unknown -> fileLocation
    Warning 27: unused variable onCreated.                                fileLocation -> warningMessage
    File "C:\bla\bla\src\InputTest.res", line 186, characters 8-18:       errorMessage -> fileLocation
    Warning 27: unused variable onCanceled.                               fileLocation -> warningMessage
    */
    @Test
    public void test_error_05() {
        String[] lines = new String[]{
                "File \"C:\\bla\\bla\\src\\InputTest.res\", line 185, characters 8-17:", //
                "Warning 27: unused variable onCreated.", //
                "File \"C:\\bla\\bla\\src\\InputTest.res\", line 186, characters 8-18:", //
                "Warning 27: unused variable onCanceled.", //
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();

        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(2, analyzer.getOutputInfo());

        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertFalse(outputInfo.isError);
        assertEquals("unused variable onCreated.", outputInfo.message);
        assertEquals(185, outputInfo.lineStart);
        assertEquals(185, outputInfo.lineEnd);
        assertEquals(8, outputInfo.colStart);
        assertEquals(17, outputInfo.colEnd);

        outputInfo = analyzer.getOutputInfo().get(1);
        assertFalse(outputInfo.isError);
        assertEquals("unused variable onCanceled.", outputInfo.message);
        assertEquals(186, outputInfo.lineStart);
        assertEquals(186, outputInfo.lineEnd);
        assertEquals(8, outputInfo.colStart);
        assertEquals(18, outputInfo.colEnd);
    }

    /*
     */
    @Test
    public void test_error_06() {
        String error = """
                FAILED: src/NotGood.cmj
                
                  We've found a bug for you!
                  C:\\project\\src\\NotGood.res:3:9
                
                  1 │ let x = (a, b) => a + b
                  2 │ 
                  3 │ let y = x(10)
                
                  This uncurried function has type (int, int) => int
                  It is applied with 1 arguments but it requires 2.
                
                FAILED: cannot make progress due to previous errors.
                """;
        String[] lines = error.split("\n");

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());

        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertTrue(outputInfo.isError);
        assertEquals("This uncurried function has type (int, int) => int It is applied with 1 arguments but it requires 2.", outputInfo.message);
        assertEquals(3, outputInfo.lineStart);
        assertEquals(3, outputInfo.lineEnd);
        assertEquals(9, outputInfo.colStart);
        assertEquals(10, outputInfo.colEnd);
    }

    @Test
    public void test_multi() {
        String error = """
                FAILED: src/Colors.ast
                
                  Syntax error!
                  C:\\myProject\\src\\Colors.res:31:23-28
                
                  29 │   let mainColor = #hex("9D4B70")
                  30 │   let dark = #hex("6C1D45)
                  31 │   let lighter = #hex("EFE7EB")
                  32 │   let light = #hex("C3A4B4")
                  33 │ }
                
                  Did you forget a `,` here?
                
                
                  Syntax error!
                  C:\\myProject\\src\\Colors.res:163:13-165:1
                
                  161 │     "#FFFFFF"
                  162 │   } else {
                  163 │     "#000000"
                  164 │   }
                  165 │ }
                
                  This string is missing a double quote at the end
                
                
                  Syntax error!
                  C:\\myProject\\src\\Colors.res:165:2
                
                  163 │     "#000000"
                  164 │   }
                  165 │ }
                
                  Did you forget a `}` here?
                
                FAILED: cannot make progress due to previous errors.
                Process finished in 97ms
                """;

        String[] lines = error.split("\n");

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(3, analyzer.getOutputInfo());

        OutputInfo outputInfo = analyzer.getOutputInfo().get(0);
        assertTrue(outputInfo.isError);
        assertEquals("Did you forget a `,` here?", outputInfo.message);
        assertEquals(31, outputInfo.lineStart);
        assertEquals(31, outputInfo.lineEnd);
        assertEquals(23, outputInfo.colStart);
        assertEquals(28, outputInfo.colEnd);

        outputInfo = analyzer.getOutputInfo().get(1);
        assertTrue(outputInfo.isError);
        assertEquals("This string is missing a double quote at the end", outputInfo.message);
        assertEquals(163, outputInfo.lineStart);
        assertEquals(165, outputInfo.lineEnd);
        assertEquals(13, outputInfo.colStart);
        assertEquals(1, outputInfo.colEnd);

        outputInfo = analyzer.getOutputInfo().get(2);
        assertTrue(outputInfo.isError);
        assertEquals("Did you forget a `}` here?", outputInfo.message);
        assertEquals(165, outputInfo.lineStart);
        assertEquals(165, outputInfo.lineEnd);
        assertEquals(2, outputInfo.colStart);
        assertEquals(3, outputInfo.colEnd);
    }

    @Test
    public void test_warning_as_error() {
        String error = """
                rescript: [3/27] src/a/File.cmj
                FAILED: src/a/File.cmj
                
                  Warning number 27 (configured as error)\s
                  C:\\dev\\src\\a\\File.res:632:3-12
                
                  630 ┆ ~currentOperationIndex,
                  631 ┆ ~keys,
                  632 ┆ ~allInputs: UUID.Map.t<MStore.Entity.Input.t>,
                  633 ┆ ~getValue: MappingValueSelector.valueGetter,
                  634 ┆ ~getInputs: MappingValueSelector.inputsGetter,
                
                  unused variable allInputs.
                
                FAILED: cannot make progress due to previous errors.
                Process finished in 1s
                """;

        String[] lines = error.split("\n");

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());

        OutputInfo outputInfo = analyzer.getOutputInfo().getFirst();
        assertTrue(outputInfo.isError);
        assertEquals("unused variable allInputs.", outputInfo.message);
        assertEquals(632, outputInfo.lineStart);
        assertEquals(632, outputInfo.lineEnd);
        assertEquals(3, outputInfo.colStart);
        assertEquals(12, outputInfo.colEnd);

    }

    @Test
    public void test_v12_syntax_error_without_failed() {
        String stderr = """
                
                  Syntax error!
                  /tmp/project/src/SynErr.res:1:13-2:0
                
                  1 │ let x = (1 +
                  2 │ 
                
                  Did you forget to write an expression here?
                """;

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : stderr.split("\n")) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo info = analyzer.getOutputInfo().getFirst();
        assertTrue(info.isError);
        assertEquals("/tmp/project/src/SynErr.res", info.path);
        assertEquals(1, info.lineStart);
        assertEquals(2, info.lineEnd);
        assertEquals(13, info.colStart);
        assertEquals(0, info.colEnd);
        assertEquals("Did you forget to write an expression here?", info.message);
    }

    @Test
    public void test_v12_type_error_without_failed() {
        String stderr = """
                
                  We've found a bug for you!
                  /tmp/project/src/TypeErr.res:1:14-20
                
                  1 │ let x: int = "hello"
                  2 │ 
                
                  This has type: string
                  But it's expected to have type: int
                  \s
                  You can convert string to int with Int.fromString.
                """;

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : stderr.split("\n")) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo info = analyzer.getOutputInfo().getFirst();
        assertTrue(info.isError);
        assertEquals("/tmp/project/src/TypeErr.res", info.path);
        assertEquals(1, info.lineStart);
        assertEquals(1, info.lineEnd);
        assertEquals(14, info.colStart);
        assertEquals(20, info.colEnd);
        assertEquals(
                "This has type: string But it's expected to have type: int You can convert string to int with Int.fromString.",
                info.message);
    }

    @Test
    public void test_v12_warning_with_unindented_footer() {
        String stderr = """
                
                  Warning number 27
                  /tmp/project/src/Warn.res:1:13
                
                  1 │ let f = (a, b) => a + 1
                  2 │ 
                
                  unused variable b.
                
                Fix this by:
                - Deleting the variable if it's not used anymore.
                - Prepending the variable name with `_` (like `_b`) to ignore that the variable is unused.
                - Using the variable somewhere.
                """;

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : stderr.split("\n")) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo info = analyzer.getOutputInfo().getFirst();
        assertFalse(info.isError);
        assertEquals("/tmp/project/src/Warn.res", info.path);
        assertEquals(1, info.lineStart);
        assertEquals(1, info.lineEnd);
        assertEquals(13, info.colStart);
        assertEquals(14, info.colEnd);
        assertEquals(
                "unused variable b. Fix this by: - Deleting the variable if it's not used anymore. - Prepending the variable name with `_` (like `_b`) to ignore that the variable is unused. - Using the variable somewhere.",
                info.message);
    }

    @Test
    public void test_v12_multi_blocks_without_failed() {
        String stderr = """
                Error in my-app
                
                  Warning number 27
                  /tmp/project/src/Warn.res:1:13
                
                  1 │ let f = (a, b) => a + 1
                  2 │ 
                
                  unused variable b.
                
                Fix this by:
                - Deleting the variable if it's not used anymore.
                
                  We've found a bug for you!
                  /tmp/project/src/TypeErr.res:1:14-20
                
                  1 │ let x: int = "hello"
                  2 │ 
                
                  This has type: string
                  But it's expected to have type: int
                
                Error in my-app
                
                  Syntax error!
                  /tmp/project/src/SynErr.res:1:13-2:0
                
                  1 │ let x = (1 +
                  2 │ 
                
                  Did you forget to write an expression here?
                
                Incremental build failed.
                """;

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : stderr.split("\n")) {
            analyzer.onTextAvailable(line);
        }

        assertSize(3, analyzer.getOutputInfo());

        OutputInfo warn = analyzer.getOutputInfo().get(0);
        assertFalse(warn.isError);
        assertEquals("/tmp/project/src/Warn.res", warn.path);
        assertEquals(1, warn.lineStart);
        assertEquals(13, warn.colStart);
        assertEquals(14, warn.colEnd);
        assertEquals("unused variable b. Fix this by: - Deleting the variable if it's not used anymore.", warn.message);

        OutputInfo typeErr = analyzer.getOutputInfo().get(1);
        assertTrue(typeErr.isError);
        assertEquals("/tmp/project/src/TypeErr.res", typeErr.path);
        assertEquals(1, typeErr.lineStart);
        assertEquals(14, typeErr.colStart);
        assertEquals(20, typeErr.colEnd);
        assertEquals("This has type: string But it's expected to have type: int", typeErr.message);

        OutputInfo synErr = analyzer.getOutputInfo().get(2);
        assertTrue(synErr.isError);
        assertEquals("/tmp/project/src/SynErr.res", synErr.path);
        assertEquals(1, synErr.lineStart);
        assertEquals(2, synErr.lineEnd);
        assertEquals(13, synErr.colStart);
        assertEquals(0, synErr.colEnd);
        assertEquals("Did you forget to write an expression here?", synErr.message);
    }

    @Test
    public void test_v12_perf_1000_lines() {
        String block = """
                  We've found a bug for you!
                  /tmp/project/src/Perf.res:10:14-20
                
                  9  │ let a = 1
                  10 │ let x: int = "hello"
                  11 │ let b = 2
                
                  This has type: string
                  But it's expected to have type: int
                
                """;
        String[] blockLines = block.split("\n", -1);
        java.util.List<String> lines = new java.util.ArrayList<>(1050);
        int blocks = 0;
        while (lines.size() < 1000) {
            java.util.Collections.addAll(lines, blockLines);
            blocks++;
        }
        lines.add("Incremental build failed.");

        // Warmup
        RescriptOutputAnalyzer warmup = new RescriptOutputAnalyzer();
        for (String line : lines) {
            warmup.onTextAvailable(line);
        }

        long startNs = System.nanoTime();
        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;

        System.out.println("RescriptOutputAnalyzer 1000-line parse time: " + elapsedMs + " ms (" + lines.size() + " lines, " + blocks + " blocks)");
        assertSize(blocks, analyzer.getOutputInfo());
        assertTrue("Expected < 50ms for 1000-line log, got " + elapsedMs + "ms", elapsedMs < 50);
    }

    @Test
    public void test_v12_warning_configured_as_error_without_failed() {
        String stderr = """
                  Warning number 27 (configured as error)
                  /tmp/project/src/WarnErr.res:4:7-12
                
                  4 │ let f = (unused) => 1
                
                  unused variable unused.
                """;

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : stderr.split("\n")) {
            analyzer.onTextAvailable(line);
        }

        assertSize(1, analyzer.getOutputInfo());
        OutputInfo info = analyzer.getOutputInfo().getFirst();
        assertTrue(info.isError);
        assertEquals("/tmp/project/src/WarnErr.res", info.path);
        assertEquals(4, info.lineStart);
        assertEquals(4, info.lineEnd);
        assertEquals(7, info.colStart);
        assertEquals(12, info.colEnd);
        assertEquals("unused variable unused.", info.message);
    }

    @Test
    public void test_syntax_error_terminated_by_process_finished_and_rescript_prefix() {
        String[] linesProcessFinished = new String[]{
                "  Syntax error!",
                "  /tmp/project/src/A.res:1:5-8",
                "",
                "  1 │ let = 1",
                "",
                "  Expected identifier",
                "Process finished in 42ms",
                "  should not be appended",
        };
        RescriptOutputAnalyzer analyzer1 = new RescriptOutputAnalyzer();
        for (String line : linesProcessFinished) {
            analyzer1.onTextAvailable(line);
        }
        assertSize(1, analyzer1.getOutputInfo());
        assertEquals("Expected identifier", analyzer1.getOutputInfo().getFirst().message);

        String[] linesRescriptPrefix = new String[]{
                "  Syntax error!",
                "  /tmp/project/src/B.res:2:3-6",
                "",
                "  2 │ let = 2",
                "",
                "  Unexpected token",
                "rescript: [2/5] src/Other.cmj",
                "  should also not be appended",
        };
        RescriptOutputAnalyzer analyzer2 = new RescriptOutputAnalyzer();
        for (String line : linesRescriptPrefix) {
            analyzer2.onTextAvailable(line);
        }
        assertSize(1, analyzer2.getOutputInfo());
        assertEquals("Unexpected token", analyzer2.getOutputInfo().getFirst().message);
    }

    @Test
    public void test_syntax_error_followed_by_legacy_file_location_with_whitespace_error_line() {
        String[] lines = new String[]{
                "  Syntax error!",
                "  /tmp/project/src/First.res:1:10-12",
                "",
                "  1 │ let x = +",
                "",
                "  Did you forget an expression?",
                "File \"/tmp/project/src/Second.res\", line 5, characters 4-9:",
                "Error: Type mismatch",
                "    ",
                "  expected int",
        };

        RescriptOutputAnalyzer analyzer = new RescriptOutputAnalyzer();
        for (String line : lines) {
            analyzer.onTextAvailable(line);
        }

        assertSize(2, analyzer.getOutputInfo());

        OutputInfo first = analyzer.getOutputInfo().get(0);
        assertTrue(first.isError);
        assertEquals("/tmp/project/src/First.res", first.path);
        assertEquals("Did you forget an expression?", first.message);

        OutputInfo second = analyzer.getOutputInfo().get(1);
        assertTrue(second.isError);
        assertEquals("/tmp/project/src/Second.res", second.path);
        assertEquals(5, second.lineStart);
        assertEquals(4, second.colStart);
        assertEquals(9, second.colEnd);
        assertEquals("Type mismatch expected int", second.message);
    }
}
