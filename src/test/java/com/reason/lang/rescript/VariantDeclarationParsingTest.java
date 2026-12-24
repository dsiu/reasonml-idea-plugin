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

    @Test
    public void test_unboxed_untagged_variant() {
        var file = parseCode("""
                @unboxed
                type t =
                  | String(string)
                  | Int(int)
                  | @as(null) Null
                  | @as(undefined) Undefined
                """);
        assertNoParserError(file);

        RPsiAnnotation unboxed = firstOfType(file, RPsiAnnotation.class);
        assertEquals("@unboxed", unboxed.getName());

        RPsiType e = first(typeExpressions(file));
        assertEquals("t", e.getName());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(4, declarations);
        assertEquals("String", declarations.get(0).getVariant().getText());
        assertSize(1, declarations.get(0).getParametersList());
        assertEquals("Int", declarations.get(1).getVariant().getText());
        assertSize(1, declarations.get(1).getParametersList());
        assertEquals("Null", declarations.get(2).getVariant().getText());
        assertEquals("@as", PsiTreeUtil.findChildOfType(declarations.get(2), RPsiAnnotation.class).getName());
        assertEquals("Undefined", declarations.get(3).getVariant().getText());
        assertEquals("@as", PsiTreeUtil.findChildOfType(declarations.get(3), RPsiAnnotation.class).getName());
    }

    @Test
    public void test_tagged_variant_with_as_inline_records() {
        var file = parseCode("""
                @tag("kind")
                type shape =
                  | @as("circle") Circle({radius: float})
                  | @as("square") Square({side: float})
                """);
        assertNoParserError(file);

        RPsiAnnotation tag = firstOfType(file, RPsiAnnotation.class);
        assertEquals("@tag", tag.getName());
        assertEquals("\"kind\"", tag.getValue().getText());

        RPsiType e = first(typeExpressions(file));
        assertEquals("shape", e.getName());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(2, declarations);
        assertEquals("Circle", declarations.get(0).getVariant().getText());
        RPsiRecord circleRec = PsiTreeUtil.findChildOfType(declarations.get(0), RPsiRecord.class);
        assertNotNull(circleRec);
        assertSize(1, circleRec.getFields());
        assertEquals("radius", circleRec.getFields().get(0).getName());

        assertEquals("Square", declarations.get(1).getVariant().getText());
        RPsiRecord squareRec = PsiTreeUtil.findChildOfType(declarations.get(1), RPsiRecord.class);
        assertNotNull(squareRec);
        assertSize(1, squareRec.getFields());
        assertEquals("side", squareRec.getFields().get(0).getName());
    }

    @Test
    public void test_untagged_variant_literal_as() {
        var file = parseCode("""
                @unboxed
                type mixed =
                  | @as(1) One
                  | @as(-1) NegOne
                  | @as("foo") Foo
                  | @as(true) True
                  | @as(false) False
                """);
        assertNoParserError(file);

        RPsiType e = first(typeExpressions(file));
        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(5, declarations);
        assertEquals("One", declarations.get(0).getVariant().getText());
        assertEquals("NegOne", declarations.get(1).getVariant().getText());
        assertEquals("Foo", declarations.get(2).getVariant().getText());
        assertEquals("True", declarations.get(3).getVariant().getText());
        assertEquals("False", declarations.get(4).getVariant().getText());
    }

    @Test
    public void test_tagged_variant_without_leading_pipe() {
        var file = parseCode("""
                @tag("kind")
                type shape = @as("circle") Circle({radius: float}) | @as("square") Square({side: float})
                """);
        assertNoParserError(file);

        RPsiType e = first(typeExpressions(file));
        assertEquals("shape", e.getName());

        List<RPsiVariantDeclaration> declarations = ORUtil.findImmediateChildrenOfClass(e.getBinding(), RPsiVariantDeclaration.class);
        assertSize(2, declarations);
        assertEquals("Circle", declarations.get(0).getVariant().getText());
        assertEquals("Square", declarations.get(1).getVariant().getText());
    }

    @Test
    public void test_annotation_after_type_alias() {
        var file = parseCode("type t = int\n@genType\nlet x = 1");
        assertNoParserError(file);

        RPsiType t = ORUtil.findImmediateFirstChildOfClass(file, RPsiType.class);
        RPsiAnnotation a = ORUtil.findImmediateFirstChildOfClass(file, RPsiAnnotation.class);
        RPsiLet l = ORUtil.findImmediateFirstChildOfClass(file, RPsiLet.class);

        assertNotNull(t);
        assertNotNull(a);
        assertNotNull(l);
        assertEquals("t", t.getName());
        assertEquals("int", t.getBinding().getText());
        assertNull(PsiTreeUtil.findChildOfType(t, RPsiAnnotation.class));
        assertEquals("@genType", a.getName());
        assertEquals("x", l.getName());
    }
}
