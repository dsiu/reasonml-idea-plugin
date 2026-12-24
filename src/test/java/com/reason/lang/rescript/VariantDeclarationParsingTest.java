package com.reason.lang.rescript;

import com.intellij.psi.util.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class VariantDeclarationParsingTest extends ResParsingTestCase {
    @Test
    public void test_basic() {
        RPsiType e = first(typeExpressions(parseCode("type color = | Black | White")));

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(2, declarations.size());
        assertEquals("Black", declarations.get(0).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(0).getVariant().getNode().getElementType());
        assertEquals("White", declarations.get(1).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(1).getVariant().getNode().getElementType());
    }

    @Test
    public void test_basic_eol() {
        RPsiType e = first(typeExpressions(parseCode("""
                type precision =
                  | YearDay
                  | YearDayMinute
                  | YearDayMinuteSecond
                """)));

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        //assertEquals(3, declarations.size());
        assertEquals("YearDay", declarations.get(0).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(0).getVariant().getNode().getElementType());
        assertEquals("YearDayMinute", declarations.get(1).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(1).getVariant().getNode().getElementType());
        assertEquals("YearDayMinuteSecond", declarations.get(2).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(2).getVariant().getNode().getElementType());
    }

    @Test
    public void test_basic2() {
        RPsiType e = first(typeExpressions(parseCode("type t = Black | White")));

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(2, declarations.size());
        assertEquals("Black", declarations.get(0).getVariant().getText());
        assertEquals("White", declarations.get(1).getVariant().getText());
    }

    @Test
    public void test_constructor() {
        RPsiType e = first(typeExpressions(parseCode("type t = | Hex(string) | Rgb(int, int, int)")));

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(2, declarations.size());
        assertEquals("Hex", declarations.get(0).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(0).getVariant().getNode().getElementType());
        assertEquals(1, declarations.get(0).getParametersList().size());
        assertEquals("Rgb", declarations.get(1).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(1).getVariant().getNode().getElementType());
        assertEquals(3, declarations.get(1).getParametersList().size());
    }

    @Test
    public void test_constructor2() {
        RPsiType e = first(typeExpressions(parseCode("type t = Hex(string) | Rgb(int, int, int)")));

        List<RPsiVariantDeclaration> declarations = new ArrayList<>(PsiTreeUtil.findChildrenOfType(e.getBinding(), RPsiVariantDeclaration.class));
        assertEquals(2, declarations.size());
        assertEquals("Hex", declarations.get(0).getVariant().getText());
        // assertTrue(declarations.get(0).getVariant().isVariant());
        assertEquals(1, declarations.get(0).getParametersList().size());
        assertEquals("Rgb", declarations.get(1).getVariant().getText());
        assertEquals(3, declarations.get(1).getParametersList().size());
    }

    @Test
    public void test_mixed() {
        RPsiType e = first(typeExpressions(parseCode("type t = | Cannot(reason) | Loose | Strict")));

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(3, declarations.size());
        assertEquals("Cannot", declarations.get(0).getVariant().getText());
        // assertTrue(declarations.get(0).getVariant().isVariant());
        assertEquals(1, declarations.get(0).getParametersList().size());
        assertEquals("Loose", declarations.get(1).getVariant().getText());
        assertEquals("Strict", declarations.get(2).getVariant().getText());
    }

    @Test
    public void test_constructor_inline_record() {
        RPsiType e = firstOfType(parseCode("type t = | X({ a:int, b:int }) | Y({ c:int })"), RPsiType.class);

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(2, declarations.size());
        assertEquals("X", declarations.get(0).getVariant().getText());
        RPsiRecord r0 = PsiTreeUtil.findChildOfType(declarations.get(0), RPsiRecord.class);
        assertSize(2, r0.getFields());
        assertEquals("Y", declarations.get(1).getVariant().getText());
        RPsiRecord r1 = PsiTreeUtil.findChildOfType(declarations.get(1), RPsiRecord.class);
        assertSize(1, r1.getFields());
    }

    @Test
    public void test_as() {
        RPsiType e = firstOfType(parseCode("""
                type t =
                | A
                | @as("B1") B
                | @as("C1") C
                """), RPsiType.class);

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertEquals(3, declarations.size());
        assertEquals("A", declarations.get(0).getVariant().getText());
        assertEquals("B", declarations.get(1).getVariant().getText());
        assertEquals("C", declarations.get(2).getVariant().getText());
    }

    @Test
    public void test_variant_type_spreads() {
        RPsiType e = first(typeExpressions(parseCode("type c = | ...a | ...b | Extra(int)")));
        assertNoParserError(e);

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(2, spreads);
        assertEquals("...a", spreads.get(0).getText());
        assertEquals("...b", spreads.get(1).getText());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(1, declarations);
        assertEquals("Extra", declarations.get(0).getVariant().getText());
        assertEquals(myTypes.A_VARIANT_NAME, declarations.get(0).getVariant().getNode().getElementType());
        assertSize(1, declarations.get(0).getParametersList());
    }

    @Test
    public void test_variant_type_spreads_multiline() {
        RPsiType e = first(typeExpressions(parseCode("""
                type c =
                  | ...a
                  | ...b
                  | Extra(int)
                """)));
        assertNoParserError(e);

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(2, spreads);
        assertEquals("...a", spreads.get(0).getText());
        assertEquals("...b", spreads.get(1).getText());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(1, declarations);
        assertEquals("Extra", declarations.get(0).getVariant().getText());
        assertSize(1, declarations.get(0).getParametersList());
    }

    @Test
    public void test_variant_type_spreads_only() {
        RPsiType e = first(typeExpressions(parseCode("type c = | ...a | ...b")));
        assertNoParserError(e);

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(2, spreads);
        assertEquals("...a", spreads.get(0).getText());
        assertEquals("...b", spreads.get(1).getText());
        assertEmpty(ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class));
    }

    @Test
    public void test_variant_type_spread_after_constructor() {
        RPsiType e = first(typeExpressions(parseCode("type c = | Extra | ...a")));
        assertNoParserError(e);

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(1, declarations);
        assertEquals("Extra", declarations.get(0).getVariant().getText());

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(1, spreads);
        assertEquals("...a", spreads.get(0).getText());
    }

    @Test
    public void test_variant_type_spread_qualified_and_parameterized() {
        RPsiType e = first(typeExpressions(parseCode("type c = | ...M.a | ...N.b<int> | Extra({ x: int })")));
        assertNoParserError(e);

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(2, spreads);
        assertEquals("...M.a", spreads.get(0).getText());
        assertEquals("...N.b<int>", spreads.get(1).getText());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(1, declarations);
        assertEquals("Extra", declarations.get(0).getVariant().getText());
        RPsiRecord record = PsiTreeUtil.findChildOfType(declarations.get(0), RPsiRecord.class);
        assertNotNull(record);
        assertSize(1, record.getFields());
    }

    @Test
    public void test_variant_type_spread_without_leading_pipe() {
        RPsiType e = first(typeExpressions(parseCode("type c = ...a | ...b | Extra")));
        assertNoParserError(e);

        List<RPsiMixinField> spreads = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiMixinField.class);
        assertSize(2, spreads);
        assertEquals("...a", spreads.get(0).getText());
        assertEquals("...b", spreads.get(1).getText());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(1, declarations);
        assertEquals("Extra", declarations.get(0).getVariant().getText());
    }

    @Test
    public void test_variant_type_spread_followed_by_let() {
        var file = parseCode("type c = | ...a | ...b\nlet x = 1");
        assertNoParserError(file);

        RPsiType t = ORUtil.findImmediateFirstChildOfClass(file, RPsiType.class);
        RPsiLet l = ORUtil.findImmediateFirstChildOfClass(file, RPsiLet.class);
        assertNotNull(t);
        assertNotNull(l);
        assertEquals("c", t.getName());
        assertEquals("x", l.getName());
    }
}
