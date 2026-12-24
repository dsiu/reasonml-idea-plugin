package com.reason.lang.rescript;

import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import com.reason.lang.core.type.ORLangTypes;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResLexerTest {
    private static final ORLangTypes T = ResTypes.INSTANCE;

    private record Token(IElementType type, String text) {
    }

    private static List<Token> lex(String input) {
        ResLexer lexer = new ResLexer();
        lexer.start(input);
        List<Token> tokens = new ArrayList<>();
        while (lexer.getTokenType() != null) {
            tokens.add(new Token(lexer.getTokenType(), lexer.getTokenText()));
            lexer.advance();
        }
        return tokens;
    }

    private static List<IElementType> lexNonWhitespaceTypes(String input) {
        List<IElementType> types = new ArrayList<>();
        for (Token token : lex(input)) {
            if (token.type != TokenType.WHITE_SPACE && token.type != T.EOL) {
                types.add(token.type);
            }
        }
        return types;
    }

    @Test
    public void test_keywords() {
        assertEquals(
                List.of(
                        T.ASYNC, T.AWAIT, T.AND, T.AS, T.ASSERT, T.CATCH,
                        T.CONSTRAINT, T.DOWNTO, T.ELSE, T.EXCEPTION, T.FOR, T.IF,
                        T.INCLUDE, T.INHERIT, T.INITIALIZER, T.LAZY, T.LIST, T.MODULE,
                        T.MUTABLE, T.NEW, T.NONREC, T.OPEN, T.PUB, T.PRI,
                        T.RAW, T.REC, T.SWITCH, T.TRY, T.TYPE, T.UNPACK,
                        T.VIRTUAL, T.WHEN, T.WHILE, T.WITH, T.UNIT, T.RAISE,
                        T.PRIVATE, T.NONE, T.SOME, T.BOOL_VALUE, T.BOOL_VALUE, T.UNDERSCORE
                ),
                lexNonWhitespaceTypes(
                        "async await and as assert catch constraint downto else exception for if "
                                + "include inherit initializer lazy list module mutable new nonrec open pub pri "
                                + "raw rec switch try type unpack virtual when while with unit raise "
                                + "private None Some false true _"
                )
        );
    }

    @Test
    public void test_lower_declaration_state() {
        assertEquals(
                List.of(T.LET, T.REC, T.LIDENT, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes("let rec foo = 1")
        );
        assertEquals(
                List.of(T.LET, T.UNDERSCORE, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes("let _ = 1")
        );
        assertEquals(
                List.of(T.LET, T.BACKSLASH, T.STRING_VALUE, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes("let \\\"exotic-name\" = 1")
        );
        assertEquals(
                List.of(T.EXTERNAL, T.LIDENT, T.COLON, T.LIDENT, T.EQ, T.STRING_VALUE),
                lexNonWhitespaceTypes("external log: int = \"log\"")
        );
    }

    @Test
    public void test_operators_and_punctuation() {
        assertEquals(
                List.of(
                        T.STRING_CONCAT, T.SHARPSHARP, T.SHORTCUT, T.ARROW, T.RIGHT_ARROW, T.LEFT_ARROW,
                        T.PIPE_FORWARD, T.EQEQEQ, T.EQEQ, T.EQ, T.NOT_EQEQ, T.NOT_EQ,
                        T.COLON_EQ, T.COLON_GT, T.LT_OR_EQUAL, T.L_AND, T.L_OR
                ),
                lexNonWhitespaceTypes("++ ## :: => -> <- |> === == = !== != := :> <= && ||")
        );

        assertEquals(
                List.of(
                        T.COMMA, T.COLON, T.SEMI, T.DOTDOTDOT, T.DOTDOT, T.DOT,
                        T.PIPE, T.LPAREN, T.RPAREN, T.LBRACE, T.RBRACE, T.LBRACKET,
                        T.RBRACKET, T.ARROBASE, T.SHARP, T.QUESTION_MARK, T.EXCLAMATION_MARK,
                        T.TILDE, T.AMPERSAND, T.LT, T.GT, T.CARRET,
                        T.PLUSDOT, T.MINUSDOT, T.SLASHDOT, T.STARDOT,
                        T.PLUS, T.MINUS, T.SLASH, T.STAR, T.PERCENT, T.BACKSLASH
                ),
                lexNonWhitespaceTypes(", : ; ... .. . | ( ) { } [ ] @ # ? ! ~ & < > ^ +. -. /. *. + - / * % \\")
        );
    }

    @Test
    public void test_strings_and_chars() {
        List<Token> stringTokens = lex("\"hello\" \"a\\\"b\\\\c\\n\\t\\x41\\o101\\065\" \"multi\nline\"");
        assertEquals(
                List.of(
                        new Token(T.STRING_VALUE, "\"hello\""),
                        new Token(TokenType.WHITE_SPACE, " "),
                        new Token(T.STRING_VALUE, "\"a\\\"b\\\\c\\n\\t\\x41\\o101\\065\""),
                        new Token(TokenType.WHITE_SPACE, " "),
                        new Token(T.STRING_VALUE, "\"multi\nline\"")
                ),
                stringTokens
        );

        List<Token> unclosed = lex("\"unterminated");
        assertEquals(List.of(new Token(T.STRING_VALUE, "\"unterminated")), unclosed);

        List<Token> charTokens = lex("'a' '\\n' '\\'' '\\\\' '\\x41'");
        assertEquals(
                List.of(T.CHAR_VALUE, T.CHAR_VALUE, T.CHAR_VALUE, T.CHAR_VALUE, T.CHAR_VALUE),
                lexNonWhitespaceTypes("'a' '\\n' '\\'' '\\\\' '\\x41'")
        );
        assertEquals("'a'", charTokens.get(0).text);
    }

    @Test
    public void test_template_literals() {
        List<Token> tokens = lex("`hello ${name}!`");
        assertEquals(
                List.of(
                        new Token(T.JS_STRING_OPEN, "`"),
                        new Token(T.STRING_VALUE, "hello "),
                        new Token(T.DOLLAR, "$"),
                        new Token(T.LBRACE, "{"),
                        new Token(T.STRING_VALUE, "name"),
                        new Token(T.RBRACE, "}"),
                        new Token(T.STRING_VALUE, "!"),
                        new Token(T.JS_STRING_CLOSE, "`")
                ),
                tokens
        );

        assertEquals(
                List.of(T.JS_STRING_OPEN, T.JS_STRING_CLOSE),
                lexNonWhitespaceTypes("``")
        );
    }

    @Test
    public void test_comments() {
        List<Token> sl = lex("// single line\nlet x = 1 // eof comment");
        assertEquals(T.SINGLE_COMMENT, sl.get(0).type);
        assertEquals("// single line\n", sl.get(0).text);
        assertEquals(T.SINGLE_COMMENT, sl.get(sl.size() - 1).type);
        assertEquals("// eof comment", sl.get(sl.size() - 1).text);

        List<Token> ml = lex("/* outer /* inner */ outer */ let x = 1");
        assertEquals(T.MULTI_COMMENT, ml.get(0).type);
        assertEquals("/* outer /* inner */ outer */", ml.get(0).text);

        List<Token> mlWithString = lex("/* \"*/\" still comment */ let y = 2");
        assertEquals(T.MULTI_COMMENT, mlWithString.get(0).type);
        assertEquals("/* \"*/\" still comment */", mlWithString.get(0).text);

        List<Token> unclosedMl = lex("/* unterminated comment");
        assertEquals(List.of(new Token(T.MULTI_COMMENT, "/* unterminated comment")), unclosedMl);
    }

    @Test
    public void test_numbers() {
        assertEquals(
                List.of(T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE),
                lexNonWhitespaceTypes("0 1_000_000 0xFF_00 0o755 0b1010_0101 42n")
        );

        assertEquals(
                List.of(T.FLOAT_VALUE, T.FLOAT_VALUE, T.FLOAT_VALUE, T.FLOAT_VALUE, T.FLOAT_VALUE),
                lexNonWhitespaceTypes("3.14 1_000.5 1e10 2.5e-3 0x1.fp+3")
        );
    }

    @Test
    public void test_jsx() {
        assertEquals(
                List.of(
                        T.LT, T.LIDENT, T.LIDENT, T.EQ, T.STRING_VALUE, T.GT,
                        T.LT, T.UIDENT, T.DOT, T.UIDENT, T.LIDENT, T.EQ, T.LBRACE, T.INT_VALUE, T.RBRACE, T.TAG_AUTO_CLOSE,
                        T.TAG_LT_SLASH, T.LIDENT, T.GT
                ),
                lexNonWhitespaceTypes("<div className=\"box\"><Sidebar.Provider count={1} /></div>")
        );
    }

    @Test
    public void test_annotations_and_extensions() {
        assertEquals(
                List.of(T.ARROBASE, T.LIDENT, T.DOT, T.LIDENT, T.ARROBASE, T.ARROBASE, T.LIDENT),
                lexNonWhitespaceTypes("@react.component @@deprecated")
        );
        assertEquals(
                List.of(T.PERCENT, T.RAW, T.LPAREN, T.STRING_VALUE, T.RPAREN),
                lexNonWhitespaceTypes("%raw(\"1 + 1\")")
        );
    }

    @Test
    public void test_identifiers_type_args_and_polyvariants() {
        assertEquals(
                List.of(T.LIDENT, T.LIDENT, T.UIDENT, T.UIDENT, T.TYPE_ARGUMENT, T.POLY_VARIANT, T.POLY_VARIANT),
                lexNonWhitespaceTypes("foo _bar' Foo Bar_1 'alpha #ok #NotFound")
        );
    }

    @Test
    public void test_throughput_10k_lines_baseline() {
        String corpus = buildCorpus(10_000);
        int lineCount = countLines(corpus);
        assertEquals(10_000, lineCount);

        ResLexer lexer = new ResLexer();

        // Warmup for JIT
        int warmupTokens = 0;
        for (int i = 0; i < 5; i++) {
            warmupTokens = lexAll(lexer, corpus);
        }
        assertTrue("Expected non-trivial token count", warmupTokens > 50_000);

        int runs = 20;
        long[] durationsNs = new long[runs];
        int lastTokenCount = 0;
        for (int i = 0; i < runs; i++) {
            long start = System.nanoTime();
            lastTokenCount = lexAll(lexer, corpus);
            durationsNs[i] = System.nanoTime() - start;
        }
        assertEquals(warmupTokens, lastTokenCount);

        Arrays.sort(durationsNs);
        double medianMs = durationsNs[runs / 2] / 1_000_000.0;
        double meanMs = Arrays.stream(durationsNs).average().orElse(0) / 1_000_000.0;
        double linesPerSec = lineCount / (medianMs / 1000.0);
        double tokensPerSec = lastTokenCount / (medianMs / 1000.0);

        System.out.printf(
                "ResLexer 10k-line baseline: lines=%d tokens=%d chars=%d median=%.3fms mean=%.3fms throughput=%.0f lines/s (%.0f tokens/s)%n",
                lineCount, lastTokenCount, corpus.length(), medianMs, meanMs, linesPerSec, tokensPerSec
        );

        assertTrue("Lexing 10k lines should complete well under 5000ms, got " + medianMs + "ms", medianMs < 5000.0);
    }

    private static int lexAll(ResLexer lexer, String corpus) {
        lexer.start(corpus);
        int count = 0;
        while (lexer.getTokenType() != null) {
            IElementType type = lexer.getTokenType();
            if (type == TokenType.BAD_CHARACTER) {
                throw new AssertionError("Unexpected BAD_CHARACTER at offset " + lexer.getTokenStart() + ": " + lexer.getTokenText());
            }
            count++;
            lexer.advance();
        }
        return count;
    }

    private static String buildCorpus(int targetLines) {
        String[] block = {
                "// Module header comment for item processing",
                "module Item = {",
                "  @genType",
                "  type status = Pending | Active(int) | Failed(string)",
                "  type t<'a> = {id: int, name: string, tags: array<'a>, ratio: float, flag: bool}",
                "  let defaultRatio = 0.75 +. 1.25e-2",
                "  let hexMask = 0xFF_00 + 0o755 + 0b1010",
                "  /* Multi-line /* nested */ comment describing format */",
                "  let formatLabel = (item: t<string>) => `Item #${item.name}: ok`",
                "  let describe = (s: status) =>",
                "    switch s {",
                "    | Pending => \"pending\"",
                "    | Active(n) if n > 0 => \"active\"",
                "    | Active(_) => \"zero\"",
                "    | Failed(msg) => \"failed: \" ++ msg",
                "    }",
                "  @react.component",
                "  let make = (~title: string, ~count: int=0) => {",
                "    let items = list{1, 2, 3}",
                "    <div className=\"card\"><Header.Title text={title} /><span>{React.int(count)}</span></div>",
                "  }",
                "}",
                "external now: unit => float = \"Date.now\"",
                "let poly = #ok",
                "let result = Some(Item.describe(Active(42)))"
        };
        StringBuilder sb = new StringBuilder(targetLines * 48);
        for (int i = 0; i < targetLines; i++) {
            sb.append(block[i % block.length]).append('\n');
        }
        return sb.toString();
    }

    private static int countLines(String text) {
        int lines = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines++;
            }
        }
        return lines;
    }
}
