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
        return lex(new ResLexer(), input);
    }

    private static List<Token> lex(ResLexer lexer, String input) {
        lexer.start(input);
        List<Token> tokens = new ArrayList<>();
        while (lexer.getTokenType() != null) {
            tokens.add(new Token(lexer.getTokenType(), lexer.getTokenText()));
            lexer.advance();
        }
        return tokens;
    }

    private static List<IElementType> lexNonWhitespaceTypes(String input) {
        return lexNonWhitespaceTypes(new ResLexer(), input);
    }

    private static List<IElementType> lexNonWhitespaceTypes(ResLexer lexer, String input) {
        List<IElementType> types = new ArrayList<>();
        for (Token token : lex(lexer, input)) {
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
                        T.PLUS, T.MINUS, T.STAR, T.PERCENT, T.BACKSLASH
                ),
                lexNonWhitespaceTypes(", : ; ... .. . | ( ) { } [ ] @ # ? ! ~ & < > ^ +. -. /. *. + - * % \\")
        );

        assertEquals(
                List.of(
                        T.STAR_STAR, T.BITWISE_NOT, T.BITWISE_OR, T.BITWISE_AND,
                        T.BITWISE_XOR, T.BITWISE_LSL, T.BITWISE_ASR, T.BITWISE_LSR
                ),
                lexNonWhitespaceTypes("** ~~~ ||| &&& ^^^ << >> >>>")
        );
    }

    @Test
    public void test_ocaml_keywords_are_identifiers() {
        List<String> ocamlOnly = List.of(
                "begin", "class", "do", "done", "end", "functor", "in", "match",
                "method", "object", "of", "or", "sig", "struct", "then", "val",
                "mod", "land", "lor", "lxor", "lsl", "lsr", "asr", "ref", "option"
        );
        List<IElementType> expected = new ArrayList<>();
        for (int i = 0; i < ocamlOnly.size(); i++) {
            expected.add(T.LIDENT);
        }
        assertEquals(expected, lexNonWhitespaceTypes(String.join(" ", ocamlOnly)));
    }

    @Test
    public void test_v12_operators_in_expressions() {
        assertEquals(
                List.of(T.INT_VALUE, T.STAR_STAR, T.INT_VALUE),
                lexNonWhitespaceTypes("2 ** 8")
        );
        assertEquals(
                List.of(T.BITWISE_NOT, T.LIDENT),
                lexNonWhitespaceTypes("~~~mask")
        );
        assertEquals(
                List.of(T.LIDENT, T.BITWISE_AND, T.LIDENT, T.BITWISE_OR, T.LIDENT, T.BITWISE_XOR, T.LIDENT),
                lexNonWhitespaceTypes("a &&& b ||| c ^^^ d")
        );
        assertEquals(
                List.of(T.LIDENT, T.BITWISE_LSL, T.INT_VALUE, T.LIDENT, T.BITWISE_ASR, T.INT_VALUE, T.LIDENT, T.BITWISE_LSR, T.INT_VALUE),
                lexNonWhitespaceTypes("x << 2 y >> 1 z >>> 1")
        );
    }

    @Test
    public void test_regex_vs_division_and_comments() {
        List<Token> simpleRegex = lex("let r = /a\\/b/gi");
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.REGEX_VALUE),
                lexNonWhitespaceTypes("let r = /a\\/b/gi")
        );
        assertEquals("/a\\/b/gi", simpleRegex.get(simpleRegex.size() - 1).text);

        List<Token> charClassRegex = lex("let r = /[a-z/]+/u");
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.REGEX_VALUE),
                lexNonWhitespaceTypes("let r = /[a-z/]+/u")
        );
        assertEquals("/[a-z/]+/u", charClassRegex.get(charClassRegex.size() - 1).text);

        List<Token> noFlags = lex("/foo/");
        assertEquals(List.of(new Token(T.REGEX_VALUE, "/foo/")), noFlags);

        assertEquals(
                List.of(T.LIDENT, T.LPAREN, T.REGEX_VALUE, T.COMMA, T.REGEX_VALUE, T.RPAREN),
                lexNonWhitespaceTypes("fn(/abc/g, /def/i)")
        );
        assertEquals(
                List.of(T.LBRACKET, T.REGEX_VALUE, T.COMMA, T.REGEX_VALUE, T.RBRACKET),
                lexNonWhitespaceTypes("[/a/, /b/]")
        );
        assertEquals(
                List.of(T.LBRACE, T.LIDENT, T.COLON, T.REGEX_VALUE, T.RBRACE),
                lexNonWhitespaceTypes("{re: /a/}")
        );

        // Division contexts
        assertEquals(
                List.of(T.LIDENT, T.SLASH, T.LIDENT, T.SLASH, T.LIDENT),
                lexNonWhitespaceTypes("a / b / c")
        );
        assertEquals(
                List.of(T.LPAREN, T.LIDENT, T.PLUS, T.LIDENT, T.RPAREN, T.SLASH, T.LIDENT),
                lexNonWhitespaceTypes("(a + b) / c")
        );
        assertEquals(
                List.of(T.LIDENT, T.LBRACKET, T.INT_VALUE, T.RBRACKET, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("arr[0] / 2")
        );
        assertEquals(
                List.of(T.LIDENT, T.LPAREN, T.INT_VALUE, T.RPAREN, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("fn(1) / 2")
        );
        assertEquals(
                List.of(T.FLOAT_VALUE, T.SLASHDOT, T.FLOAT_VALUE),
                lexNonWhitespaceTypes("1.0 /. 2.0")
        );

        // Comments disambiguation
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE, T.SLASH, T.INT_VALUE, T.SINGLE_COMMENT),
                lexNonWhitespaceTypes("let x = 10 / 2 // comment")
        );
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE, T.MULTI_COMMENT, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("let x = 10 /* comment */ / 2")
        );
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.MULTI_COMMENT, T.REGEX_VALUE),
                lexNonWhitespaceTypes("let r = /* comment */ /abc/g")
        );

        // Unterminated regex stops at EOL
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.REGEX_VALUE, T.LET, T.LIDENT, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes("let r = /unterminated\nlet x = 1")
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
                        new Token(T.LIDENT, "name"),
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

        // Expression tokens inside ${...}
        assertEquals(
                List.of(
                        T.JS_STRING_OPEN, T.STRING_VALUE, T.DOLLAR, T.LBRACE,
                        T.LIDENT, T.PLUS, T.LIDENT, T.LPAREN, T.LIDENT, T.RPAREN,
                        T.RBRACE, T.JS_STRING_CLOSE
                ),
                lexNonWhitespaceTypes("`sum=${a + fn(b)}`")
        );

        // Nested braces inside ${...}
        assertEquals(
                List.of(
                        T.JS_STRING_OPEN, T.STRING_VALUE, T.DOLLAR, T.LBRACE,
                        T.LBRACE, T.LIDENT, T.COLON, T.INT_VALUE, T.RBRACE, T.DOT, T.LIDENT,
                        T.RBRACE, T.JS_STRING_CLOSE
                ),
                lexNonWhitespaceTypes("`val=${{a: 1}.a}`")
        );

        // Nested template inside ${...}
        assertEquals(
                List.of(
                        T.JS_STRING_OPEN, T.STRING_VALUE, T.DOLLAR, T.LBRACE,
                        T.JS_STRING_OPEN, T.STRING_VALUE, T.DOLLAR, T.LBRACE, T.LIDENT, T.RBRACE, T.JS_STRING_CLOSE,
                        T.RBRACE, T.JS_STRING_CLOSE
                ),
                lexNonWhitespaceTypes("`outer ${`inner ${x}`}`")
        );

        // Escaped backticks and dollars
        List<Token> escaped = lex("`escaped \\`backtick\\` and \\${notInterp} and \\$foo and \\\\`");
        assertEquals(
                List.of(
                        new Token(T.JS_STRING_OPEN, "`"),
                        new Token(T.STRING_VALUE, "escaped \\`backtick\\` and \\${notInterp} and \\$foo and \\\\"),
                        new Token(T.JS_STRING_CLOSE, "`")
                ),
                escaped
        );

        // Regex and division inside ${...}
        assertEquals(
                List.of(T.JS_STRING_OPEN, T.DOLLAR, T.LBRACE, T.REGEX_VALUE, T.RBRACE, T.JS_STRING_CLOSE),
                lexNonWhitespaceTypes("`${/foo/g}`")
        );
        assertEquals(
                List.of(T.JS_STRING_OPEN, T.DOLLAR, T.LBRACE, T.LIDENT, T.SLASH, T.LIDENT, T.RBRACE, T.JS_STRING_CLOSE),
                lexNonWhitespaceTypes("`${x / y}`")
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

        // BigInt literals
        assertEquals(
                List.of(T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE, T.INT_VALUE),
                lexNonWhitespaceTypes("0n 123n 1_000_000n 0xFFn 0o755n 0b1010n")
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
                List.of(
                        T.LIDENT, T.LIDENT, T.UIDENT, T.UIDENT, T.TYPE_ARGUMENT,
                        T.POLY_VARIANT, T.POLY_VARIANT, T.POLY_VARIANT, T.POLY_VARIANT, T.POLY_VARIANT, T.POLY_VARIANT
                ),
                lexNonWhitespaceTypes("foo _bar' Foo Bar_1 'alpha #ok #NotFound #\"foo-bar\" #\"a\\\"b\" #123 #0")
        );
    }

    @Test
    public void test_dict_contextual_keyword() {
        // dict followed immediately by { is lexed as DICT
        assertEquals(
                List.of(T.DICT, T.LBRACE, T.RBRACE),
                lexNonWhitespaceTypes("dict{}")
        );
        assertEquals(
                List.of(
                        T.DICT, T.LBRACE, T.STRING_VALUE, T.COLON,
                        T.DICT, T.LBRACE, T.STRING_VALUE, T.COLON, T.INT_VALUE, T.RBRACE,
                        T.RBRACE
                ),
                lexNonWhitespaceTypes("dict{\"a\": dict{\"b\": 1}}")
        );
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.DICT, T.LBRACE, T.RBRACE),
                lexNonWhitespaceTypes("let dict = dict{}")
        );
        assertEquals(
                List.of(T.LET, T.DICT, T.LBRACE, T.STRING_VALUE, T.COLON, T.LIDENT, T.RBRACE, T.EQ, T.LIDENT),
                lexNonWhitespaceTypes("let dict{\"a\": x} = d")
        );

        // dict NOT followed immediately by { remains LIDENT
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes("let dict = 1")
        );
        assertEquals(
                List.of(T.TYPE, T.LIDENT, T.EQ, T.LIDENT, T.LT, T.LIDENT, T.GT),
                lexNonWhitespaceTypes("type t = dict<int>")
        );
        assertEquals(
                List.of(T.UIDENT, T.DOT, T.LIDENT, T.LPAREN, T.LIDENT, T.COMMA, T.STRING_VALUE, T.RPAREN),
                lexNonWhitespaceTypes("Dict.get(dict, \"a\")")
        );
        assertEquals(
                List.of(T.LBRACE, T.LIDENT, T.COLON, T.INT_VALUE, T.RBRACE),
                lexNonWhitespaceTypes("{dict: 1}")
        );
        assertEquals(
                List.of(
                        T.SWITCH, T.LIDENT, T.LBRACE,
                        T.PIPE, T.DICT, T.LBRACE, T.STRING_VALUE, T.COLON, T.LIDENT, T.RBRACE, T.ARROW, T.LIDENT,
                        T.RBRACE
                ),
                lexNonWhitespaceTypes("switch dict { | dict{\"a\": a} => a }")
        );
        assertEquals(
                List.of(T.IF, T.LIDENT, T.LBRACE, T.INT_VALUE, T.RBRACE),
                lexNonWhitespaceTypes("if dict { 1 }")
        );
        assertEquals(
                List.of(T.LIDENT, T.LBRACE, T.RBRACE),
                lexNonWhitespaceTypes("dict_foo{}")
        );
        assertEquals(
                List.of(T.EXTERNAL, T.LIDENT, T.COLON, T.LIDENT, T.EQ, T.STRING_VALUE),
                lexNonWhitespaceTypes("external dict: int = \"dict\"")
        );
    }

    @Test
    public void test_template_deep_nesting_resizes_stack() {
        int depth = 10;
        StringBuilder input = new StringBuilder();
        List<IElementType> expected = new ArrayList<>();
        for (int i = 0; i < depth; i++) {
            input.append("`${");
            expected.add(T.JS_STRING_OPEN);
            expected.add(T.DOLLAR);
            expected.add(T.LBRACE);
        }
        input.append("x");
        expected.add(T.LIDENT);
        for (int i = 0; i < depth; i++) {
            input.append("}`");
            expected.add(T.RBRACE);
            expected.add(T.JS_STRING_CLOSE);
        }
        input.append(" let after = 2");
        expected.addAll(List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE));

        assertEquals(expected, lexNonWhitespaceTypes(input.toString()));
    }

    @Test
    public void test_lexer_reuse_resets_state_after_unterminated_constructs() {
        ResLexer lexer = new ResLexer();

        lex(lexer, "`${x");
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes(lexer, "let a = 1")
        );

        lex(lexer, "/[a");
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.REGEX_VALUE),
                lexNonWhitespaceTypes(lexer, "let r = /ok/g")
        );

        lex(lexer, "/* \"unclosed");
        assertEquals(
                List.of(T.MULTI_COMMENT, T.LET, T.LIDENT, T.EQ, T.INT_VALUE),
                lexNonWhitespaceTypes(lexer, "/* ok */ let b = 2")
        );
    }

    @Test
    public void test_single_line_comment_preserves_div_state() {
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.SINGLE_COMMENT, T.REGEX_VALUE),
                lexNonWhitespaceTypes("let r = // c\n/abc/g")
        );
        assertEquals(
                List.of(T.LET, T.LIDENT, T.EQ, T.INT_VALUE, T.SINGLE_COMMENT, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("let x = 10 // c\n/ 2")
        );
    }

    @Test
    public void test_division_after_additional_value_tokens() {
        assertEquals(
                List.of(T.LBRACE, T.LIDENT, T.COLON, T.INT_VALUE, T.RBRACE, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("{a: 1} / 2")
        );
        assertEquals(
                List.of(T.FLOAT_VALUE, T.SLASH, T.FLOAT_VALUE),
                lexNonWhitespaceTypes("1.5 / 2.0")
        );
        assertEquals(
                List.of(T.UIDENT, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("Foo / 2")
        );
        assertEquals(
                List.of(T.STRING_VALUE, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("\"a\" / 2")
        );
        assertEquals(
                List.of(T.JS_STRING_OPEN, T.STRING_VALUE, T.JS_STRING_CLOSE, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("`a` / 2")
        );
        assertEquals(
                List.of(T.REGEX_VALUE, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("/a/ / 2")
        );
        assertEquals(
                List.of(T.LT, T.LIDENT, T.TAG_AUTO_CLOSE, T.SLASH, T.INT_VALUE),
                lexNonWhitespaceTypes("<div /> / 2")
        );
    }

    @Test
    public void test_standalone_dollar_outside_template() {
        assertEquals(List.of(new Token(T.DOLLAR, "$")), lex("$"));
    }

    @Test
    public void test_template_edge_cases() {
        assertTemplatePlainBody("`cost $5\n$foo`", true, "cost $5\n$foo");
        assertTemplatePlainBody("`price$`", true, "price$");
        assertTemplatePlainBody("`$$`", true, "$$");
        assertTemplatePlainBody("`unterminated", false, "unterminated");
        assertTemplatePlainBody("`trailing\\", false, "trailing\\");
    }

    private static void assertTemplatePlainBody(String input, boolean closed, String expectedBody) {
        List<Token> tokens = lex(input);
        assertTrue("Expected at least 2 tokens for " + input, tokens.size() >= 2);
        assertEquals(new Token(T.JS_STRING_OPEN, "`"), tokens.get(0));
        int bodyEnd = closed ? tokens.size() - 1 : tokens.size();
        if (closed) {
            assertEquals(new Token(T.JS_STRING_CLOSE, "`"), tokens.get(tokens.size() - 1));
        }
        StringBuilder body = new StringBuilder();
        for (int i = 1; i < bodyEnd; i++) {
            assertEquals(T.STRING_VALUE, tokens.get(i).type);
            body.append(tokens.get(i).text);
        }
        assertEquals(expectedBody, body.toString());
    }

    @Test
    public void test_regex_edge_cases() {
        assertEquals(List.of(new Token(T.REGEX_VALUE, "/\\[a/g")), lex("/\\[a/g"));
        assertEquals(List.of(new Token(T.REGEX_VALUE, "/[a\\]/]/g")), lex("/[a\\]/]/g"));

        List<Token> eolTokens = lex("let r = /unterminated\nlet x = 1");
        int regexIdx = -1;
        for (int i = 0; i < eolTokens.size(); i++) {
            if (eolTokens.get(i).type == T.REGEX_VALUE) {
                regexIdx = i;
                break;
            }
        }
        assertTrue("Expected REGEX_VALUE token", regexIdx >= 0);
        assertEquals("/unterminated", eolTokens.get(regexIdx).text);
        assertEquals(new Token(T.EOL, "\n"), eolTokens.get(regexIdx + 1));

        List<Token> eofTokens = lex("let r = /unterminated");
        assertEquals(new Token(T.REGEX_VALUE, "/unterminated"), eofTokens.get(eofTokens.size() - 1));
    }

    @Test
    public void test_polyvariant_edge_cases() {
        List<Token> valid = lex("#\"\" #0xFF #1_000");
        assertEquals(
                List.of(
                        new Token(T.POLY_VARIANT, "#\"\""),
                        new Token(TokenType.WHITE_SPACE, " "),
                        new Token(T.POLY_VARIANT, "#0xFF"),
                        new Token(TokenType.WHITE_SPACE, " "),
                        new Token(T.POLY_VARIANT, "#1_000")
                ),
                valid
        );

        assertEquals(
                List.of(T.SHARP, T.STRING_VALUE),
                lexNonWhitespaceTypes("#\"abc\n")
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
