package com.reason.lang.rescript;

import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class PolyVariantParsingTest extends ResParsingTestCase {
    @Test
    public void test_basic_LIdent() {
        RPsiLet e = firstOfType(parseCode("let x = #red"), RPsiLet.class);
        RPsiLowerSymbol ev = firstOfType(e.getBinding(), RPsiLowerSymbol.class);

        assertEquals("#red", ev.getText());
        assertEquals(myTypes.POLY_VARIANT, ev.getNode().getElementType());
    }

    @Test
    public void test_basic_UIdent() {
        RPsiUpperSymbol e = firstOfType(parseCode("let _ = #Red;"), RPsiUpperSymbol.class);

        assertEquals("#Red", e.getText());
        assertEquals(myTypes.POLY_VARIANT, e.getNode().getElementType());
    }

    @Test
    public void test_pattern_match_constant() {
        PsiFile file = parseCode("let unwrapValue = x => switch x {"
                + "  | #String(s) => toJsUnsafe(s) "
                + "  | #bool(b) => toJsUnsafe(Js.Boolean.to_js_boolean(b))"
                + "}");
        Collection<PsiNamedElement> expressions = expressions(file);

        assertEquals(1, expressions.size());

        Collection<RPsiPatternMatch> matches = PsiTreeUtil.findChildrenOfType(first(expressions), RPsiPatternMatch.class);
        assertEquals(2, matches.size());
    }

    @Test
    public void test_open_variant() {
        RPsiType e = firstOfType(parseCode("type t = [> #a | Other.t | #b ]"), RPsiType.class);

        RPsiPolyVariantConstraint c = PsiTreeUtil.findChildOfType(e, RPsiPolyVariantConstraint.class);
        assertTrue(c.isOpen());
        assertSize(3, PsiTreeUtil.findChildrenOfType(c, RPsiVariantDeclaration.class));
    }

    @Test
    public void test_closed_variant() {
        RPsiType e = firstOfType(parseCode("type t = [< #a | Other.t | #b ]"), RPsiType.class);

        RPsiPolyVariantConstraint c = PsiTreeUtil.findChildOfType(e, RPsiPolyVariantConstraint.class);
        assertFalse(c.isOpen());
        assertSize(3, PsiTreeUtil.findChildrenOfType(c, RPsiVariantDeclaration.class));
    }

    @Test
    public void test_with_path() {
        RPsiPolyVariantConstraint e = firstOfType(parseCode("let visibility: [< Css.Types.Length.t | Css.Types.Visibility.t ] => layoutRule"), RPsiPolyVariantConstraint.class);

        List<RPsiVariantDeclaration> v = new ArrayList<>(PsiTreeUtil.findChildrenOfType(e, RPsiVariantDeclaration.class));
        assertSize(2, v);
        assertEquals("Css.Types.Length.t", v.get(0).getText());
        assertEquals("Css.Types.Visibility.t", v.get(1).getText());
    }

    @Test
    public void test_string_and_int_polyvariants() {
        RPsiLet e1 = firstOfType(parseCode("let x = #\"foo-bar\""), RPsiLet.class);
        assertNoParserError(e1);
        RPsiLowerSymbol pv1 = firstOfType(e1.getBinding(), RPsiLowerSymbol.class);
        assertEquals("#\"foo-bar\"", pv1.getText());
        assertEquals(myTypes.POLY_VARIANT, pv1.getNode().getElementType());

        RPsiLet e2 = firstOfType(parseCode("let y = #123"), RPsiLet.class);
        assertNoParserError(e2);
        RPsiLowerSymbol pv2 = firstOfType(e2.getBinding(), RPsiLowerSymbol.class);
        assertEquals("#123", pv2.getText());
        assertEquals(myTypes.POLY_VARIANT, pv2.getNode().getElementType());

        RPsiType t = firstOfType(parseCode("type status = [ #\"not-found\" | #200 | #ok ]"), RPsiType.class);
        assertNoParserError(t);
        assertSize(3, PsiTreeUtil.findChildrenOfType(t, RPsiVariantDeclaration.class));
    }

    @Test
    public void test_string_and_int_polyvariants_in_switch_and_escaped() {
        RPsiSwitch s = firstOfType(parseCode("switch x { | #\"a\\\"b\" => 1 | #200 => 2 | _ => 0 }"), RPsiSwitch.class);
        assertNoParserError(s);

        List<RPsiPatternMatch> patterns = s.getPatterns();
        assertSize(3, patterns);

        RPsiLowerSymbol pv0 = PsiTreeUtil.findChildOfType(patterns.get(0), RPsiLowerSymbol.class);
        assertNotNull(pv0);
        assertEquals("#\"a\\\"b\"", pv0.getText());
        assertEquals(myTypes.POLY_VARIANT, pv0.getNode().getElementType());
        assertEquals("1", patterns.get(0).getBody().getText());

        RPsiLowerSymbol pv1 = PsiTreeUtil.findChildOfType(patterns.get(1), RPsiLowerSymbol.class);
        assertNotNull(pv1);
        assertEquals("#200", pv1.getText());
        assertEquals(myTypes.POLY_VARIANT, pv1.getNode().getElementType());
        assertEquals("2", patterns.get(1).getBody().getText());

        assertEquals("0", patterns.get(2).getBody().getText());
    }
}
