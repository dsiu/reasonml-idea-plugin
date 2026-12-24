package com.reason.lang.rescript;

import com.intellij.openapi.editor.colors.*;
import com.intellij.openapi.fileTypes.*;
import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.reason.ide.highlight.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class OperatorAndRegexParsingTest extends ResParsingTestCase {
    @Test
    public void test_v12_operators() {
        PsiFile file = parseCode("""
                let p = 2 ** 8
                let m = ~~~mask
                let b = a &&& b ||| c ^^^ d
                let s = (x << 2) + (y >> 1) + (z >>> 1)
                let big = 123n + 0xFFn
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(5, lets);
        assertEquals("2 ** 8", lets.get(0).getBinding().getText());
        assertEquals("~~~mask", lets.get(1).getBinding().getText());
        assertEquals("a &&& b ||| c ^^^ d", lets.get(2).getBinding().getText());
        assertEquals("(x << 2) + (y >> 1) + (z >>> 1)", lets.get(3).getBinding().getText());
        assertEquals("123n + 0xFFn", lets.get(4).getBinding().getText());
    }

    @Test
    public void test_regex_and_division() {
        PsiFile file = parseCode("""
                let r1 = /a\\/b/gi
                let r2 = /[a-z/]+/u
                let d = a / b / c
                let hit = Re.test(/foo/i, input)
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(4, lets);
        assertEquals("/a\\/b/gi", lets.get(0).getBinding().getText());
        assertEquals("/[a-z/]+/u", lets.get(1).getBinding().getText());
        assertEquals("a / b / c", lets.get(2).getBinding().getText());
        assertEquals("Re.test(/foo/i, input)", lets.get(3).getBinding().getText());
    }

    @Test
    public void test_ocaml_keyword_named_variables() {
        PsiFile file = parseCode("""
                let val = 1
                let end = 2
                let match = 3
                let object = 4
                let begin = 5
                let class = 6
                let method = 7
                let option = 8
                let ref = 9
                let in = 10
                let mod = 11
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(11, lets);
        assertEquals("val", lets.get(0).getName());
        assertEquals("end", lets.get(1).getName());
        assertEquals("match", lets.get(2).getName());
        assertEquals("object", lets.get(3).getName());
        assertEquals("begin", lets.get(4).getName());
        assertEquals("class", lets.get(5).getName());
        assertEquals("method", lets.get(6).getName());
        assertEquals("option", lets.get(7).getName());
        assertEquals("ref", lets.get(8).getName());
        assertEquals("in", lets.get(9).getName());
        assertEquals("mod", lets.get(10).getName());
    }

    @Test
    public void test_triple_nested_generics_with_gt_gt_gt() {
        RPsiType e = first(typeExpressions(parseCode("type t = option<array<option<string>>>")));
        assertNoParserError(e);
        RPsiOption option = PsiTreeUtil.findChildOfType(e, RPsiOption.class);
        assertNotNull(option);
        assertEquals("option<array<option<string>>>", option.getText());
    }

    @Test
    public void test_syntax_highlighter_v12_tokens() {
        SyntaxHighlighter highlighter = new ResSyntaxHighlighterFactory().getSyntaxHighlighter(null, null);

        assertEquals(ORSyntaxHighlighter.STRING_, highlighter.getTokenHighlights(ResTypes.INSTANCE.REGEX_VALUE)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.STAR_STAR)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_NOT)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_OR)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_AND)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_XOR)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_LSL)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_ASR)[0]);
        assertEquals(ORSyntaxHighlighter.OPERATION_SIGN_, highlighter.getTokenHighlights(ResTypes.INSTANCE.BITWISE_LSR)[0]);

        // Removed OCaml keywords are no longer highlighted as keywords
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.VAL).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.OBJECT).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.METHOD).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.REF).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.IN).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.ASR).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.CLASS).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.FUNCTOR).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.LAND).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.LOR).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.LSL).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.LSR).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.LXOR).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.MOD).length);
        assertEquals(0, highlighter.getTokenHighlights(ResTypes.INSTANCE.OR).length);
    }

    @Test
    public void test_bitwise_shifts_in_function_call_args() {
        PsiFile file = parseCode("let r = fn(y >> 1, z >>> 1)");
        assertNoParserError(file);

        RPsiFunctionCall call = PsiTreeUtil.findChildOfType(file, RPsiFunctionCall.class);
        assertNotNull(call);
        List<RPsiParameterReference> params = call.getParameters();
        assertSize(2, params);
        assertEquals("y >> 1", params.get(0).getText());
        assertEquals("z >>> 1", params.get(1).getText());
    }

    @Test
    public void test_removed_ocaml_keywords_in_records_dot_access_and_jsx() {
        PsiFile file = parseCode("""
                let cfg = {ref: 1, method: "GET"}
                let v = obj.ref
                let el = <div ref={r} method="POST" match={m} option={o} />
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(3, lets);

        RPsiRecord record = ORUtil.findImmediateFirstChildOfClass(lets.get(0).getBinding(), RPsiRecord.class);
        assertNotNull(record);
        assertSize(2, record.getFields());
        assertEquals("ref", record.getFields().get(0).getName());
        assertEquals("method", record.getFields().get(1).getName());

        assertEquals("obj.ref", lets.get(1).getBinding().getText());

        RPsiTag tag = PsiTreeUtil.findChildOfType(lets.get(2).getBinding(), RPsiTag.class);
        assertNotNull(tag);
        assertSize(4, tag.getProperties());
    }
}
