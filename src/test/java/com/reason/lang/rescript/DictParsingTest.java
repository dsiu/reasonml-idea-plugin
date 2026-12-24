package com.reason.lang.rescript;

import com.intellij.openapi.fileTypes.*;
import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.reason.ide.files.*;
import com.reason.ide.highlight.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class DictParsingTest extends ResParsingTestCase {
    @Test
    public void test_empty_dict() {
        RPsiLet e = firstOfType(parseCode("let d = dict{}"), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject dict = ORUtil.findImmediateFirstChildOfClass(e.getBinding(), RPsiJsObject.class);
        assertNotNull(dict);
        assertEquals("dict{}", dict.getText());
        assertEmpty(dict.getFields());
    }

    @Test
    public void test_basic_dict() {
        RPsiLet e = firstOfType(parseCode("let d = dict{\"key\": value, \"other\": 1 + 2}"), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject dict = ORUtil.findImmediateFirstChildOfClass(e.getBinding(), RPsiJsObject.class);
        assertNotNull(dict);
        List<RPsiObjectField> fields = dict.getFields();
        assertSize(2, fields);
        assertEquals("key", fields.get(0).getName());
        assertEquals("value", fields.get(0).getValue().getText());
        assertEquals("other", fields.get(1).getName());
        assertEquals("1 + 2", fields.get(1).getValue().getText());
    }

    @Test
    public void test_multiline_and_trailing_comma() {
        RPsiLet e = firstOfType(parseCode("""
                let d = dict{
                  "a": 1,
                  "b": "two",
                }
                """), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject dict = ORUtil.findImmediateFirstChildOfClass(e.getBinding(), RPsiJsObject.class);
        assertNotNull(dict);
        List<RPsiObjectField> fields = dict.getFields();
        assertSize(2, fields);
        assertEquals("a", fields.get(0).getName());
        assertEquals("1", fields.get(0).getValue().getText());
        assertEquals("b", fields.get(1).getName());
        assertEquals("\"two\"", fields.get(1).getValue().getText());
    }

    @Test
    public void test_nested_dict() {
        RPsiLet e = firstOfType(parseCode("let d = dict{\"a\": dict{\"b\": 1, \"c\": dict{}}}"), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject outer = ORUtil.findImmediateFirstChildOfClass(e.getBinding(), RPsiJsObject.class);
        assertNotNull(outer);
        assertSize(1, outer.getFields());
        assertEquals("a", outer.getFields().get(0).getName());

        RPsiJsObject inner = ORUtil.findImmediateFirstChildOfClass(outer.getFields().get(0).getValue(), RPsiJsObject.class);
        assertNotNull(inner);
        List<RPsiObjectField> innerFields = inner.getFields();
        assertSize(2, innerFields);
        assertEquals("b", innerFields.get(0).getName());
        assertEquals("1", innerFields.get(0).getValue().getText());
        assertEquals("c", innerFields.get(1).getName());

        RPsiJsObject emptyInner = ORUtil.findImmediateFirstChildOfClass(innerFields.get(1).getValue(), RPsiJsObject.class);
        assertNotNull(emptyInner);
        assertEquals("dict{}", emptyInner.getText());
        assertEmpty(emptyInner.getFields());
    }

    @Test
    public void test_dict_complex_values() {
        RPsiLet e = firstOfType(parseCode("""
                let d = dict{
                  "fn": x => x + 1,
                  "fn2": () => (),
                  "ternary": cond ? "yes" : "no",
                  "opt": Some(1),
                  "none": None,
                  "arr": [1, 2],
                  "rec": {x: 1},
                }
                """), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject dict = ORUtil.findImmediateFirstChildOfClass(e.getBinding(), RPsiJsObject.class);
        assertNotNull(dict);
        assertSize(7, dict.getFields());
    }

    @Test
    public void test_dict_in_function_call_and_jsx() {
        FileBase f = parseCode("""
                let x = fn(dict{"a": 1}, dict{})
                let el = <Comp data={dict{"k": v}} />
                let p = dict{"a": 1}->Dict.get("a")
                let t = dict{} == d ? 1 : 2
                """);
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(4, lets);
        assertSize(2, PsiTreeUtil.findChildrenOfType(lets.get(0), RPsiJsObject.class));
        assertSize(1, PsiTreeUtil.findChildrenOfType(lets.get(1), RPsiJsObject.class));
        assertSize(1, PsiTreeUtil.findChildrenOfType(lets.get(2), RPsiJsObject.class));
        assertNotNull(PsiTreeUtil.findChildOfType(lets.get(3), RPsiTernary.class));
    }

    @Test
    public void test_dict_pattern_empty() {
        RPsiSwitch s = firstOfType(parseCode("""
                switch d {
                | dict{} => "empty"
                | _ => "other"
                }
                """), RPsiSwitch.class);
        assertNoParserError(s);

        List<RPsiPatternMatch> patterns = s.getPatterns();
        assertSize(2, patterns);
        RPsiJsObject dictPattern = ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiJsObject.class);
        assertNotNull(dictPattern);
        assertEquals("dict{}", dictPattern.getText());
        assertEquals("\"empty\"", patterns.get(0).getBody().getText());
        assertEquals("\"other\"", patterns.get(1).getBody().getText());
    }

    @Test
    public void test_dict_pattern_basic() {
        RPsiSwitch s = firstOfType(parseCode("""
                switch d {
                | dict{"name": name} => Console.log(name)
                | _ => ()
                }
                """), RPsiSwitch.class);
        assertNoParserError(s);

        List<RPsiPatternMatch> patterns = s.getPatterns();
        assertSize(2, patterns);

        RPsiPatternMatch p0 = patterns.get(0);
        RPsiJsObject dictPattern = ORUtil.findImmediateFirstChildOfClass(p0, RPsiJsObject.class);
        assertNotNull(dictPattern);
        assertSize(1, dictPattern.getFields());
        RPsiObjectField field = dictPattern.getFields().get(0);
        assertEquals("name", field.getName());
        RPsiLowerSymbol binding = PsiTreeUtil.findChildOfType(field.getValue(), RPsiLowerSymbol.class);
        assertNotNull(binding);
        assertEquals("name", binding.getText());
        assertEquals("Console.log(name)", p0.getBody().getText());
    }

    @Test
    public void test_dict_pattern_option_and_wildcard() {
        RPsiSwitch s = firstOfType(parseCode("""
                switch d {
                | dict{"a": Some(x), "b": _} => x
                | dict{"a": None, "b": "hello"} => 0
                | _ => -1
                }
                """), RPsiSwitch.class);
        assertNoParserError(s);

        List<RPsiPatternMatch> patterns = s.getPatterns();
        assertSize(3, patterns);

        RPsiJsObject p0Dict = ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiJsObject.class);
        assertNotNull(p0Dict);
        List<RPsiObjectField> p0Fields = p0Dict.getFields();
        assertSize(2, p0Fields);
        assertEquals("a", p0Fields.get(0).getName());
        assertEquals("Some(x)", p0Fields.get(0).getValue().getText());
        assertEquals("b", p0Fields.get(1).getName());
        assertEquals("_", p0Fields.get(1).getValue().getText());
        assertEquals("x", patterns.get(0).getBody().getText());

        RPsiJsObject p1Dict = ORUtil.findImmediateFirstChildOfClass(patterns.get(1), RPsiJsObject.class);
        assertNotNull(p1Dict);
        assertSize(2, p1Dict.getFields());
        assertEquals("0", patterns.get(1).getBody().getText());

        assertEquals("-1", patterns.get(2).getBody().getText());
    }

    @Test
    public void test_dict_pattern_nested() {
        RPsiSwitch s = firstOfType(parseCode("""
                switch d {
                | dict{"user": dict{"name": name, "age": age}} => (name, age)
                | _ => ("", 0)
                }
                """), RPsiSwitch.class);
        assertNoParserError(s);

        List<RPsiPatternMatch> patterns = s.getPatterns();
        assertSize(2, patterns);

        RPsiJsObject outer = ORUtil.findImmediateFirstChildOfClass(patterns.get(0), RPsiJsObject.class);
        assertNotNull(outer);
        assertSize(1, outer.getFields());
        assertEquals("user", outer.getFields().get(0).getName());

        RPsiJsObject inner = ORUtil.findImmediateFirstChildOfClass(outer.getFields().get(0).getValue(), RPsiJsObject.class);
        assertNotNull(inner);
        assertSize(2, inner.getFields());
        assertEquals("name", inner.getFields().get(0).getName());
        assertEquals("age", inner.getFields().get(1).getName());
        assertEquals("(name, age)", patterns.get(0).getBody().getText());
    }

    @Test
    public void test_dict_pattern_guard_alias_group_and_condition() {
        FileBase f = parseCode("""
                let a = switch d {
                | dict{"x": x} if x > 0 => x
                | dict{"a": 1} as matched => matched
                | dict{"a": 2} | dict{"b": 3} => 1
                | _ => 0
                }
                let b = switch dict{"a": 1} {
                | dict{"a": x} => x
                | _ => 0
                }
                """);
        assertNoParserError(f);

        List<RPsiSwitch> switches = new ArrayList<>(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));
        assertSize(2, switches);

        List<RPsiPatternMatch> pA = switches.get(0).getPatterns();
        assertSize(5, pA);
        assertNotNull(PsiTreeUtil.findChildOfType(pA.get(0), RPsiGuard.class));
        assertEquals("x", pA.get(0).getBody().getText());
        assertEquals("matched", pA.get(1).getBody().getText());
        assertEquals("1", pA.get(3).getBody().getText());
        assertEquals("0", pA.get(4).getBody().getText());

        RPsiSwitch sB = switches.get(1);
        assertEquals("dict{\"a\": 1}", sB.getCondition().getText());
        assertSize(2, sB.getPatterns());
        assertEquals("x", sB.getPatterns().get(0).getBody().getText());
    }

    @Test
    public void test_dict_pattern_in_variant_tuple_array() {
        FileBase f = parseCode("""
                let a = switch x {
                | Some(dict{"a": a}) => a
                | _ => 0
                }
                let b = switch pair {
                | (dict{"a": a}, dict{"b": b}) => a + b
                | _ => 0
                }
                let c = switch arr {
                | [dict{"a": a}] => a
                | _ => 0
                }
                """);
        assertNoParserError(f);

        List<RPsiSwitch> switches = new ArrayList<>(PsiTreeUtil.findChildrenOfType(f, RPsiSwitch.class));
        assertSize(3, switches);
        assertEquals("a", switches.get(0).getPatterns().get(0).getBody().getText());
        assertEquals("a + b", switches.get(1).getPatterns().get(0).getBody().getText());
        assertEquals("a", switches.get(2).getPatterns().get(0).getBody().getText());
    }

    @Test
    public void test_dict_as_identifier_and_type() {
        FileBase f = parseCode("""
                let dict = 1
                type t = dict<int>
                let d: dict<string> = dict{"a": "hello"}
                let x = Dict.get(dict, "a")
                let r = {dict: 1}
                let s = switch dict {
                | dict{"a": a} => a
                | _ => 0
                }
                let fn = async () => await dict{"a": 1}
                """);
        assertNoParserError(f);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(f, RPsiLet.class);
        assertSize(6, lets);
        assertEquals("dict", lets.get(0).getName());
        assertEquals("d", lets.get(1).getName());
        assertEquals("dict<string>", lets.get(1).getSignature().getText());
        assertNotNull(ORUtil.findImmediateFirstChildOfClass(lets.get(1).getBinding(), RPsiJsObject.class));

        RPsiType typeDecl = ORUtil.findImmediateFirstChildOfClass(f, RPsiType.class);
        assertNotNull(typeDecl);
        assertEquals("dict<int>", typeDecl.getBinding().getText());

        RPsiRecord rec = ORUtil.findImmediateFirstChildOfClass(lets.get(3).getBinding(), RPsiRecord.class);
        assertNotNull(rec);
        assertEquals("dict", rec.getFields().get(0).getName());

        RPsiSwitch sw = PsiTreeUtil.findChildOfType(lets.get(4), RPsiSwitch.class);
        assertNotNull(sw);
        assertEquals("dict", sw.getCondition().getText());
        assertSize(2, sw.getPatterns());
    }

    @Test
    public void test_dict_syntax_highlighting() {
        SyntaxHighlighter highlighter = new ResSyntaxHighlighterFactory().getSyntaxHighlighter(null, null);
        assertEquals(ORSyntaxHighlighter.KEYWORD_, highlighter.getTokenHighlights(ResTypes.INSTANCE.DICT)[0]);
    }

    @Test
    public void test_await_dict() {
        RPsiLet e = firstOfType(parseCode("let fn = async () => await dict{\"a\": 1}"), RPsiLet.class);
        assertNoParserError(e);

        PsiElement[] awaitTokens = PsiTreeUtil.collectElements(e, el -> el.getNode().getElementType() == myTypes.AWAIT);
        assertEquals(1, awaitTokens.length);
        assertFalse(awaitTokens[0] instanceof RPsiLowerSymbol);
        assertFalse(awaitTokens[0].getParent() instanceof RPsiLowerSymbol);

        RPsiJsObject dict = PsiTreeUtil.findChildOfType(e, RPsiJsObject.class);
        assertNotNull(dict);
        assertEquals("dict{\"a\": 1}", dict.getText());
    }

    @Test
    public void test_let_dict_destructuring() {
        RPsiLet e = firstOfType(parseCode("let dict{\"a\": x, \"b\": Some(y)} = d"), RPsiLet.class);
        assertNoParserError(e);

        RPsiJsObject dictPattern = PsiTreeUtil.findChildOfType(e, RPsiJsObject.class);
        assertNotNull(dictPattern);
        List<RPsiObjectField> fields = dictPattern.getFields();
        assertSize(2, fields);
        assertEquals("a", fields.get(0).getName());
        assertEquals("x", fields.get(0).getValue().getText());
        assertEquals("b", fields.get(1).getName());
        assertEquals("Some(y)", fields.get(1).getValue().getText());
        assertEquals("d", e.getBinding().getText());
    }
}
