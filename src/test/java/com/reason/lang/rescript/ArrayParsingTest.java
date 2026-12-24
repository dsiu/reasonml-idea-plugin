package com.reason.lang.rescript;

import com.intellij.psi.util.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class ArrayParsingTest extends ResParsingTestCase {
    @Test
    public void test_basic() {
        RPsiLet e = firstOfType(parseCode("let a = [1, 2, 3]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        assertEquals("[1, 2, 3]", array.getText());
        assertEmpty(ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class));
    }

    @Test
    public void test_single_spread() {
        RPsiLet e = firstOfType(parseCode("let a = [...items]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        assertEquals("[...items]", array.getText());
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(1, mixins);
        assertEquals("...items", mixins.get(0).getText());
    }

    @Test
    public void test_multiple_spreads() {
        RPsiLet e = firstOfType(parseCode("let a = [...a, 1, ...b]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        assertEquals("[...a, 1, ...b]", array.getText());
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(2, mixins);
        assertEquals("...a", mixins.get(0).getText());
        assertEquals("...b", mixins.get(1).getText());
    }

    @Test
    public void test_trailing_spread() {
        RPsiLet e = firstOfType(parseCode("let a = [1, ...rest]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(1, mixins);
        assertEquals("...rest", mixins.get(0).getText());
    }

    @Test
    public void test_spread_with_ternary_and_call() {
        RPsiLet e = firstOfType(parseCode("let a = [...fn(1, 2), cond ? 1 : 2, ...b]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(2, mixins);
        assertEquals("...fn(1, 2)", mixins.get(0).getText());
        assertEquals("...b", mixins.get(1).getText());

        RPsiTernary ternary = PsiTreeUtil.findChildOfType(array, RPsiTernary.class);
        assertNotNull(ternary);
        assertEquals("cond ? 1 : 2", ternary.getText());
    }

    @Test
    public void test_multiline_spreads() {
        RPsiLet e = firstOfType(parseCode("""
                let a = [
                  ...a,
                  1,
                  ...b,
                ]
                """), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(2, mixins);
        assertEquals("...a", mixins.get(0).getText());
        assertEquals("...b", mixins.get(1).getText());
    }

    @Test
    public void test_array_spread_in_switch_pattern() {
        RPsiSwitch e = firstOfType(parseCode("switch arr { | [x, ...rest] => rest | [] => [] }"), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        RPsiArray array = PsiTreeUtil.findChildOfType(patterns.get(0), RPsiArray.class);
        assertNotNull(array);
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(1, mixins);
        assertEquals("...rest", mixins.get(0).getText());
        assertEquals("rest", patterns.get(0).getBody().getText());
        assertEquals("[]", patterns.get(1).getBody().getText());
    }

    @Test
    public void test_array_spread_in_let_pattern() {
        RPsiLet e = firstOfType(parseCode("let [x, ...rest] = arr"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = PsiTreeUtil.findChildOfType(e, RPsiArray.class);
        assertNotNull(array);
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(array, RPsiMixinField.class);
        assertSize(1, mixins);
        assertEquals("...rest", mixins.get(0).getText());
        assertEquals("arr", e.getBinding().getText());
    }

    @Test
    public void test_array_with_coercion_items() {
        RPsiLet e = firstOfType(parseCode("let arr = [a :> t, b :> u]"), RPsiLet.class);
        assertNoParserError(e);

        RPsiArray array = (RPsiArray) e.getBinding().getFirstChild();
        assertEquals("[a :> t, b :> u]", array.getText());
        List<RPsiSignature> sigs = new ArrayList<>(PsiTreeUtil.findChildrenOfType(array, RPsiSignature.class));
        assertSize(2, sigs);
        assertEquals("t", sigs.get(0).getText());
        assertEquals("u", sigs.get(1).getText());
    }
}
