package com.reason.lang.rescript;

import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class StringTemplateParsingTest extends ResParsingTestCase {
    @Test
    public void test_basic_new() {
        List<RPsiLet> es = ORUtil.findImmediateChildrenOfClass(parseCode("let x = `this is a ${var} Template string`\nlet y = 1"), RPsiLet.class);

        RPsiLetBinding b = first(es).getBinding();

        assertSize(2, es);
        assertEquals("`this is a ${var} Template string`", b.getText());

        RPsiInterpolation inter = (RPsiInterpolation) b.getFirstChild();
        Collection<PsiElement> parts = ORUtil.findImmediateChildrenOfType(inter, myTypes.STRING_VALUE);
        assertSize(2, parts);
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(inter, RPsiInterpolationReference.class);
        assertEquals("var", ref.getText());
    }

    @Test
    public void test_ref_only_new() {
        RPsiLetBinding b = firstOfType(parseCode("let x = `${var}`"), RPsiLet.class).getBinding();

        assertEquals("`${var}`", b.getText());

        RPsiInterpolation inter = (RPsiInterpolation) b.getFirstChild();
        Collection<PsiElement> parts = ORUtil.findImmediateChildrenOfType(inter, myTypes.C_INTERPOLATION_PART);
        assertEmpty(parts);
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(inter, RPsiInterpolationReference.class);
        assertEquals("var", ref.getText());
    }

    @Test
    public void test_string_new() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `url(\"${var}\")`"), RPsiInterpolation.class);

        assertNoParserError(e);
        List<RPsiLiteralString> strings = ORUtil.findImmediateChildrenOfClass(e, RPsiLiteralString.class);
        assertEquals("url(\"", strings.get(0).getText());
        assertEquals("\")", strings.get(1).getText());
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class);
        assertEquals("var", ref.getText());
    }

    @Test
    public void test_string_old() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = j`url(\"${var}\")`"), RPsiInterpolation.class);

        assertNoParserError(e);
        List<RPsiLiteralString> strings = ORUtil.findImmediateChildrenOfClass(e, RPsiLiteralString.class);
        assertEquals("url(\"", strings.get(0).getText());
        assertEquals("\")", strings.get(1).getText());
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class);
        assertEquals("var", ref.getText());
    }

    @Test
    public void test_unbalanced_new() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `url(\"${var\")`"), RPsiInterpolation.class);

        assertNoParserError(e);
        assertNull(ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class));
        assertEquals("`url(\"${var\")`", e.getText());
    }

    @Test
    public void test_no_ref_braces() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `style {color:red}`"), RPsiInterpolation.class);

        assertNoParserError(e);
        assertNull(ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class));
        assertNull(ORUtil.findImmediateFirstChildOfType(e, myTypes.LBRACE));
        assertNull(ORUtil.findImmediateFirstChildOfType(e, myTypes.RBRACE));
    }

    @Test
    public void test_no_ref_dollar() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `style $color:red`"), RPsiInterpolation.class);

        assertNoParserError(e);
        assertNull(ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class));
        assertNull(ORUtil.findImmediateFirstChildOfType(e, myTypes.DOLLAR));
    }

    @Test
    public void test_no_ref_in_ref() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `test{ ${noref ${ref} }`"), RPsiInterpolation.class);

        assertNoParserError(e);
        assertEquals("ref", ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class).getText());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/353
    @Test
    public void test_GH_353() {
        RPsiLet e = firstOfType(parseCode("let _ = `${rowStart} / ${colStart}`"), RPsiLet.class);
        RPsiLetBinding binding = e.getBinding();
        RPsiInterpolation inter = (RPsiInterpolation) binding.getFirstChild();

        List<RPsiInterpolationReference> refs = ORUtil.findImmediateChildrenOfClass(inter, RPsiInterpolationReference.class);
        assertSize(2, refs);
        assertEquals("rowStart", refs.get(0).getText());
        assertEquals("colStart", refs.get(1).getText());
    }

    @Test
    public void test_nested_braces_and_escapes() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `val=${{a: 1}.a} and \\`escaped\\` and \\${notRef}`"), RPsiInterpolation.class);
        assertNoParserError(e);
        List<RPsiInterpolationReference> refs = ORUtil.findImmediateChildrenOfClass(e, RPsiInterpolationReference.class);
        assertSize(1, refs);
        assertEquals("{a: 1}.a", refs.get(0).getText());
    }

    @Test
    public void test_expression_in_interpolation() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `sum=${a + fn(b)}`"), RPsiInterpolation.class);
        assertNoParserError(e);
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class);
        assertEquals("a + fn(b)", ref.getText());
        RPsiFunctionCall call = PsiTreeUtil.findChildOfType(ref, RPsiFunctionCall.class);
        assertNotNull(call);
        assertEquals("fn", call.getName());
        List<RPsiLowerSymbol> symbols = new ArrayList<>(PsiTreeUtil.findChildrenOfType(ref, RPsiLowerSymbol.class));
        assertSize(3, symbols);
        assertEquals("a", symbols.get(0).getText());
        assertEquals("fn", symbols.get(1).getText());
        assertEquals("b", symbols.get(2).getText());
    }

    @Test
    public void test_tagged_template() {
        RPsiLet e = firstOfType(parseCode("let q = sql`select * from users where id = ${id}`"), RPsiLet.class);
        assertNoParserError(e);

        RPsiLetBinding binding = e.getBinding();
        assertEquals("sql`select * from users where id = ${id}`", binding.getText());
        RPsiLowerSymbol tag = ORUtil.findImmediateFirstChildOfClass(binding, RPsiLowerSymbol.class);
        assertNotNull(tag);
        assertEquals("sql", tag.getText());

        RPsiInterpolation inter = ORUtil.findImmediateFirstChildOfClass(binding, RPsiInterpolation.class);
        assertNotNull(inter);
        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(inter, RPsiInterpolationReference.class);
        assertEquals("id", ref.getText());
        RPsiLowerSymbol idSym = ORUtil.findImmediateFirstChildOfClass(ref, RPsiLowerSymbol.class);
        assertNotNull(idSym);
        assertEquals("id", idSym.getText());
    }

    @Test
    public void test_tagged_template_module_path() {
        RPsiLet e = firstOfType(parseCode("let q = Db.sql`select ${a} from ${b}`"), RPsiLet.class);
        assertNoParserError(e);

        RPsiInterpolation inter = PsiTreeUtil.findChildOfType(e, RPsiInterpolation.class);
        assertNotNull(inter);
        List<RPsiInterpolationReference> refs = ORUtil.findImmediateChildrenOfClass(inter, RPsiInterpolationReference.class);
        assertSize(2, refs);
        assertEquals("a", refs.get(0).getText());
        assertNotNull(ORUtil.findImmediateFirstChildOfClass(refs.get(0), RPsiLowerSymbol.class));
        assertEquals("b", refs.get(1).getText());
        assertNotNull(ORUtil.findImmediateFirstChildOfClass(refs.get(1), RPsiLowerSymbol.class));
    }

    @Test
    public void test_nested_template_in_interpolation() {
        RPsiInterpolation outer = firstOfType(parseCode("let _ = `outer ${`inner ${x}`}`"), RPsiInterpolation.class);
        assertNoParserError(outer);

        RPsiInterpolationReference outerRef = ORUtil.findImmediateFirstChildOfClass(outer, RPsiInterpolationReference.class);
        assertEquals("`inner ${x}`", outerRef.getText());
        RPsiInterpolation inner = ORUtil.findImmediateFirstChildOfClass(outerRef, RPsiInterpolation.class);
        assertNotNull(inner);
        RPsiInterpolationReference innerRef = ORUtil.findImmediateFirstChildOfClass(inner, RPsiInterpolationReference.class);
        assertEquals("x", innerRef.getText());
        assertNotNull(ORUtil.findImmediateFirstChildOfClass(innerRef, RPsiLowerSymbol.class));
    }

    @Test
    public void test_ternary_in_interpolation() {
        RPsiInterpolation e = firstOfType(parseCode("let _ = `val=${cond ? a : b}`"), RPsiInterpolation.class);
        assertNoParserError(e);

        RPsiInterpolationReference ref = ORUtil.findImmediateFirstChildOfClass(e, RPsiInterpolationReference.class);
        assertEquals("cond ? a : b", ref.getText());
        RPsiTernary ternary = ORUtil.findImmediateFirstChildOfClass(ref, RPsiTernary.class);
        assertNotNull(ternary);
        assertEquals("cond", ternary.getCondition().getText());
        assertEquals("a", ternary.getThenExpression().getText());
        assertEquals("b", ternary.getElseExpression().getText());
    }

    @Test
    public void test_unterminated_interpolation_at_eof() {
        PsiFile file = parseCode("let _ = `unterminated ${x");
        assertNotNull(file);
        assertNull(PsiTreeUtil.findChildOfType(file, RPsiInterpolationReference.class));
    }
}
