package com.reason.lang.rescript;

import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.reason.ide.files.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class SwitchParsingTest extends ResParsingTestCase {
    @Test
    public void test_pattern_variant() {
        FileBase f = parseCode("switch x { | Variant1(x) => x\n () | Variant2 => () }");

        assertEquals(1, childrenCount(f));
        RPsiSwitch switch_ = first(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));
        assertNotNull(switch_);

        RPsiBinaryCondition condition = ORUtil.findImmediateFirstChildOfClass(switch_, RPsiBinaryCondition.class);
        assertEquals("x", condition.getText());

        List<RPsiPatternMatch> patterns = switch_.getPatterns();
        assertSize(2, patterns);

        assertEmpty(PsiTreeUtil.findChildrenOfType(switch_, RPsiVariantDeclaration.class));

        // first pattern
        RPsiPatternMatch p1 = patterns.get(0);
        assertEquals("Variant1(x) => x\n ()", p1.getText());
        RPsiPatternMatchBody p1Body = p1.getBody();
        assertEquals("x\n ()", p1Body.getText());
        // assertNotNull(ORUtil.findImmediateFirstChildOfClass(p1Body, RPsiUnit.class));

        // second pattern
        RPsiPatternMatch p2 = patterns.get(1);
        assertEquals("Variant2 => ()", p2.getText());
        RPsiPatternMatchBody p2Body = p2.getBody();
        assertEquals("()", p2Body.getText());
        // assertNotNull(ORUtil.findImmediateFirstChildOfClass(p1Body, RPsiUnit.class));
    }

    @Test
    public void test_pattern_option() {
        FileBase f = parseCode("switch x { | Some(y) => z\n () | None => () }");

        assertEquals(1, childrenCount(f));
        RPsiSwitch switch_ = first(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));
        assertNotNull(switch_);

        RPsiBinaryCondition condition = switch_.getCondition();
        assertEquals("x", condition.getText());

        List<RPsiPatternMatch> patterns = switch_.getPatterns();
        assertSize(2, patterns);

        assertEmpty(PsiTreeUtil.findChildrenOfType(switch_, RPsiVariantDeclaration.class));

        // first pattern
        RPsiPatternMatch p1 = patterns.get(0);
        RPsiPatternMatchBody p1Body = p1.getBody();
        assertEquals("z\n ()", p1Body.getText());
        // assertNotNull(ORUtil.findImmediateFirstChildOfClass(p1Body, RPsiUnit.class));

        // second pattern
        RPsiPatternMatch p2 = patterns.get(1);
        RPsiPatternMatchBody p2Body = p2.getBody();
        assertEquals("()", p2Body.getText());
        // assertNotNull(ORUtil.findImmediateFirstChildOfClass(p2Body, RPsiUnit.class));
    }

    @Test
    public void test_pattern_token_type() {
        PsiFile psiFile = parseCode("switch action { | Incr => counter + 1 }");

        RPsiSwitch switch_ = first(PsiTreeUtil.findChildrenOfType(psiFile, RPsiSwitch.class));
        Collection<RPsiPatternMatch> patterns = PsiTreeUtil.findChildrenOfType(switch_, RPsiPatternMatch.class);
        assertSize(1, patterns);
        RPsiPatternMatch psiPatternMatch = patterns.iterator().next();
        RPsiPatternMatch patternMatch = patterns.iterator().next();
        RPsiUpperSymbol variant = ORUtil.findImmediateFirstChildOfClass(patternMatch, RPsiUpperSymbol.class);
        // assertTrue(variant.isVariant());
        assertEquals("Incr", variant.getText());
        assertEquals("counter + 1", psiPatternMatch.getBody().getText());
    }

    @Test
    public void test_pattern_match() {
        FileBase f = parseCode("switch p { | Typedtree.Partial => \"Partial\" | Total => \"Total\" }");
        RPsiSwitch e = first(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);

        RPsiPatternMatch m1 = patterns.get(0);
        assertEquals("Typedtree", PsiTreeUtil.findChildOfType(m1, RPsiUpperSymbol.class).getText());
        assertEquals("\"Partial\"", m1.getBody().getText());

        RPsiPatternMatch m2 = patterns.get(1);
        assertEquals("\"Total\"", m2.getBody().getText());
    }

    @Test
    public void test_pattern_match_2() {
        FileBase f = parseCode("let greeting = name => switch name { | FirstName(fn) => \"hello \" ++ fn | LastName(ln) => \"hello \" ++ ln }");
        RPsiSwitch e = first(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
    }

    @Test
    public void test_let() {
        RPsiLet e = firstOfType(parseCode("let makeId = () => switch id { | None => text | Some(i) => i }"), RPsiLet.class);

        RPsiFunction function = e.getFunction();
        assertEquals("switch id { | None => text | Some(i) => i }", function.getBody().getText());
    }

    @Test
    public void test_react() {
        FileBase psiFile = parseCode("switch reasonStateUpdate { | NoUpdate => (None, curTotalState) | Update(nextReasonState) => (None, {\"reasonState\": nextReasonState}) }");

        assertEquals(1, childrenCount(psiFile));
        RPsiSwitch e = (RPsiSwitch) psiFile.getChildren()[0];

        assertEquals("reasonStateUpdate", e.getCondition().getText());
        assertSize(2, e.getPatterns());
    }

    @Test
    public void test_tuple() {
        RPsiSwitch e = firstOfType(parseCode("switch (a, b, c) { | (None, Some(x), _) => do(. z) | (_, _, _) => let x = 1\n () }"), RPsiSwitch.class);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        assertEquals("(None, Some(x), _) => do(. z)", patterns.get(0).getText());
        assertEquals("(_, _, _) => let x = 1\n ()", patterns.get(1).getText());
    }

    @Test
    public void test_switch_of_switch() {
        RPsiSwitch e = firstOfType(parseCode("switch a { | None => switch b { | X => 1 | Y => 2 } | Some(_) => 3 }"), RPsiSwitch.class);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        assertEquals("None => switch b { | X => 1 | Y => 2 }", patterns.get(0).getText());
        assertEquals("Some(_) => 3", patterns.get(1).getText());
        RPsiSwitch inner = PsiTreeUtil.findChildOfType(patterns.get(0), RPsiSwitch.class);
        assertSize(2, inner.getPatterns());
    }

    @Test
    public void test_switch_of_switch_2() {
        RPsiFunction e = firstOfType(parseCode("""
                <Table prop={(. x) => {
                    switch x {
                    | Some(_) =>
                        switch colIndex {
                        | 2 => rowIndex > keys->length ? React.null : <Comp />
                        | _ => React.null
                        }
                    }
                }}/>
                """), RPsiFunction.class);

        List<RPsiSwitch> ess = new ArrayList<>(PsiTreeUtil.findChildrenOfType(e.getBody(), RPsiSwitch.class));
        RPsiSwitch es0 = ess.get(0);
        RPsiSwitch es1 = ess.get(1);
        assertSize(1, es0.getPatterns());
        assertSize(2, es1.getPatterns());
        assertEquals("rowIndex > keys->length ? React.null : <Comp />", es1.getPatterns().get(0).getBody().getText());
        RPsiTernary es1t = PsiTreeUtil.findChildOfType(es1.getPatterns().get(0).getBody(), RPsiTernary.class);
        assertEquals("rowIndex > keys->length", es1t.getCondition().getText());
    }

    @Test
    public void test_group() {
        RPsiSwitch e = firstOfType(parseCode("switch x { | V1(y) => Some(y) | V2(_) | Empty | Unknown => None }"), RPsiSwitch.class);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(4, patterns);
        assertEquals("V1(y) => Some(y)", patterns.get(0).getText());
        assertEquals("V2(_)", patterns.get(1).getText());
        assertEquals("Empty", patterns.get(2).getText());
        assertEquals("Unknown => None", patterns.get(3).getText());
    }

    @Test
    public void test_guard() {
        RPsiSwitch e = firstOfType(parseCode("let _ = switch x { | M1 if x == 1 => 2 | _ => 3 }"), RPsiSwitch.class);

        assertSize(2, e.getPatterns());
        assertEquals("2", e.getPatterns().get(0).getBody().getText());
        assertEquals("3", e.getPatterns().get(1).getBody().getText());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/275
    @Test
    public void test_GH_275() {
        RPsiFunction e = firstOfType(parseCode("items->Belt.Array.map(i => switch (i: t) { | Value => 1 })"), RPsiFunction.class);

        assertEquals("i => switch (i: t) { | Value => 1 }", e.getText());
        RPsiSwitch s = (RPsiSwitch) e.getBody().getFirstChild();
        assertEquals("(i: t)", s.getCondition().getText());
        assertEquals("Value => 1", s.getPatterns().get(0).getText());
    }

    @Test
    public void test_GH_275b() {
        RPsiSwitch e = firstOfType(parseCode("switch (a, b) { | (Some(a'), Some(b')) => let _ = switch x { | None => None } }"), RPsiSwitch.class);

        assertEquals("switch (a, b) { | (Some(a'), Some(b')) => let _ = switch x { | None => None } }", e.getText());
        assertEquals("let _ = switch x { | None => None }", e.getPatterns().get(0).getBody().getText());
    }

    @Test
    public void test_variant_pattern_spread() {
        RPsiSwitch e = firstOfType(parseCode("switch x { | ...a => handleA(x) | Extra => 0 }"), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        assertEquals("...a => handleA(x)", patterns.get(0).getText());
        RPsiMixinField spread = ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiMixinField.class);
        assertNotNull(spread);
        assertEquals("...a", spread.getText());
        assertEquals("handleA(x)", patterns.get(0).getBody().getText());

        assertEquals("Extra => 0", patterns.get(1).getText());
        assertEquals("0", patterns.get(1).getBody().getText());
    }

    @Test
    public void test_variant_pattern_spread_multiple_and_as() {
        RPsiSwitch e = firstOfType(parseCode("""
                switch x {
                | ...a as y => handleA(y)
                | ...b => 1
                | Extra => 2
                }
                """), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(3, patterns);
        assertNotNull(ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiMixinField.class));
        assertEquals("handleA(y)", patterns.get(0).getBody().getText());
        assertEquals("...b", ORUtil.findImmediateFirstChildOfClass(patterns.get(1), RPsiMixinField.class).getText());
        assertEquals("1", patterns.get(1).getBody().getText());
        assertEquals("2", patterns.get(2).getBody().getText());
    }

    @Test
    public void test_variant_pattern_spread_qualified() {
        RPsiSwitch e = firstOfType(parseCode("switch x { | ...M.a => 1 | ...N.b => 2 }"), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        assertEquals("...M.a", ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiMixinField.class).getText());
        assertEquals("1", patterns.get(0).getBody().getText());
        assertEquals("...N.b", ORUtil.findImmediateFirstChildOfClass(patterns.get(1), RPsiMixinField.class).getText());
        assertEquals("2", patterns.get(1).getBody().getText());
    }

    @Test
    public void test_variant_pattern_spread_grouped() {
        RPsiSwitch e = firstOfType(parseCode("switch x { | ...a | ...b => 1 | Extra => 2 }"), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(3, patterns);
        assertEquals("...a", patterns.get(0).getText());
        assertEquals("...b => 1", patterns.get(1).getText());
        assertEquals("1", patterns.get(1).getBody().getText());
        assertEquals("Extra => 2", patterns.get(2).getText());
    }

    @Test
    public void test_variant_pattern_spread_guard() {
        RPsiSwitch e = firstOfType(parseCode("switch x { | ...a if cond => 1 | Extra => 2 }"), RPsiSwitch.class);
        assertNoParserError(e);

        List<RPsiPatternMatch> patterns = e.getPatterns();
        assertSize(2, patterns);
        assertEquals("...a", ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiMixinField.class).getText());
        assertNotNull(PsiTreeUtil.findChildOfType(patterns.get(0), RPsiGuard.class));
        assertEquals("1", patterns.get(0).getBody().getText());
        assertEquals("2", patterns.get(1).getBody().getText());
    }

    @Test
    public void test_coercion_parenthesized() {
        RPsiLet e = firstOfType(parseCode("let y = (x :> targetType)"), RPsiLet.class);
        assertNoParserError(e);

        assertNull(e.getSignature());
        assertEquals("(x :> targetType)", e.getBinding().getText());
        RPsiSignature sig = PsiTreeUtil.findChildOfType(e.getBinding(), RPsiSignature.class);
        assertNotNull(sig);
        assertEquals("targetType", sig.getText());
    }

    @Test
    public void test_coercion_unparenthesized() {
        FileBase f = parseCode("let y = x :> targetType\nlet z = 1");
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(2, lets);
        assertNull(lets.get(0).getSignature());
        assertEquals("x :> targetType", lets.get(0).getBinding().getText());
        RPsiSignature sig = PsiTreeUtil.findChildOfType(lets.get(0).getBinding(), RPsiSignature.class);
        assertNotNull(sig);
        assertEquals("targetType", sig.getText());
        assertEquals("z", lets.get(1).getName());
    }

    @Test
    public void test_coercion_generic_and_nested() {
        FileBase f = parseCode("let y = (x :> M.t<int>)\nlet z = x :> array<option<int>>");
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(2, lets);
        assertEquals("M.t<int>", PsiTreeUtil.findChildOfType(lets.get(0).getBinding(), RPsiSignature.class).getText());
        assertEquals("array<option<int>>", PsiTreeUtil.findChildOfType(lets.get(1).getBinding(), RPsiSignature.class).getText());
    }

    @Test
    public void test_coercion_function_call_and_args() {
        FileBase f = parseCode("let y = fn(a) :> targetType\nlet z = fn(a :> t, b :> u)");
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(2, lets);
        assertEquals("fn(a) :> targetType", lets.get(0).getBinding().getText());
        assertEquals("targetType", PsiTreeUtil.findChildOfType(lets.get(0).getBinding(), RPsiSignature.class).getText());

        List<RPsiSignature> argSigs = new ArrayList<>(PsiTreeUtil.findChildrenOfType(lets.get(1).getBinding(), RPsiSignature.class));
        assertSize(2, argSigs);
        assertEquals("t", argSigs.get(0).getText());
        assertEquals("u", argSigs.get(1).getText());
    }

    @Test
    public void test_coercion_function_type() {
        RPsiLet e = firstOfType(parseCode("let y = (x :> (int, string) => unit)"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("(x :> (int, string) => unit)", e.getBinding().getText());
        RPsiSignature sig = PsiTreeUtil.findChildOfType(e.getBinding(), RPsiSignature.class);
        assertNotNull(sig);
        assertEquals("(int, string) => unit", sig.getText());
    }

    @Test
    public void test_coercion_in_switch_condition() {
        RPsiSwitch s1 = firstOfType(parseCode("switch (x :> t) { | A => 1 }"), RPsiSwitch.class);
        assertNoParserError(s1);
        assertEquals("(x :> t)", s1.getCondition().getText());
        assertSize(1, s1.getPatterns());
        assertEquals("1", s1.getPatterns().get(0).getBody().getText());

        RPsiSwitch s2 = firstOfType(parseCode("switch x :> t { | A => 1 }"), RPsiSwitch.class);
        assertNoParserError(s2);
        assertEquals("x :> t", s2.getCondition().getText());
        assertSize(1, s2.getPatterns());
        assertEquals("1", s2.getPatterns().get(0).getBody().getText());
    }

    @Test
    public void test_coercion_multiline() {
        RPsiLet e = firstOfType(parseCode("let y = x\n  :> targetType"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("x\n  :> targetType", e.getBinding().getText());
        assertEquals("targetType", PsiTreeUtil.findChildOfType(e.getBinding(), RPsiSignature.class).getText());
    }

    @Test
    public void test_coercion_multiline_after_operator() {
        FileBase f = parseCode("let y = x :>\n  targetType\nlet z = 1");
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(2, lets);
        assertNull(lets.get(0).getSignature());
        assertEquals("x :>\n  targetType", lets.get(0).getBinding().getText());
        RPsiSignature sig = PsiTreeUtil.findChildOfType(lets.get(0).getBinding(), RPsiSignature.class);
        assertNotNull(sig);
        assertEquals("targetType", sig.getText());
        assertEquals("z", lets.get(1).getName());
    }

    @Test
    public void test_coercion_multiline_after_function_call() {
        FileBase f = parseCode("let y = fn(a)\n  :> targetType\nlet z = 1");
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(2, lets);
        assertNull(lets.get(0).getSignature());
        assertEquals("fn(a)\n  :> targetType", lets.get(0).getBinding().getText());
        RPsiSignature sig = PsiTreeUtil.findChildOfType(lets.get(0).getBinding(), RPsiSignature.class);
        assertNotNull(sig);
        assertEquals("targetType", sig.getText());
        assertEquals("z", lets.get(1).getName());
    }
}
