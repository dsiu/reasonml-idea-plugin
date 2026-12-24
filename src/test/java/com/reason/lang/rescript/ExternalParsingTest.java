package com.reason.lang.rescript;

import com.intellij.psi.util.*;
import com.reason.lang.core.*;
import com.reason.lang.core.psi.*;
import com.reason.lang.core.psi.impl.*;
import org.junit.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
public class ExternalParsingTest extends ResParsingTestCase {
    @Test
    public void test_basic() {
        RPsiExternal e = firstOfType(parseCode("external global : t = \"global\""), RPsiExternal.class);

        RPsiSignature signature = e.getSignature();
        assertEquals("t", signature.getText());
        assertEquals("global", e.getExternalName());
    }

    @Test
    public void test_signature_function() {
        RPsiExternal e = firstOfType(parseCode("external props : string => string = \"\""), RPsiExternal.class);

        RPsiSignature signature = e.getSignature();
        assertEquals("string => string", signature.getText());
        assertTrue(e.isFunction());
    }

    @Test
    public void test_with_string() {
        RPsiExternal e = firstOfType(parseCode("external reactIntlJsReactClass: ReasonReact.reactClass = \"FormattedMessage\""), RPsiExternal.class);

        assertEquals("ReasonReact.reactClass", e.getSignature().asText(getLangProps()));
        assertFalse(e.isFunction());
        assertEquals("FormattedMessage", e.getExternalName());
    }

    @Test
    public void test_with_empty_string() {
        RPsiExternal e = firstOfType(parseCode("external reactIntlJsReactClass: ReasonReact.reactClass = \"\""), RPsiExternal.class);

        assertEquals("ReasonReact.reactClass", e.getSignature().asText(getLangProps()));
        assertFalse(e.isFunction());
        assertEquals("", e.getExternalName());
    }

    @Test
    public void test_named_param() {
        RPsiExternal e = firstOfType(parseCode("external props : (~value:string) => string = \"\""), RPsiExternal.class);

        RPsiSignature signature = e.getSignature();
        assertEquals("(~value:string) => string", signature.getText());
        assertTrue(e.isFunction());
    }

    @Test
    public void test_string() {
        RPsiExternal e = firstOfType(parseCode("external string: string => reactElement = \"%identity\""), RPsiExternal.class);

        assertEquals("string", e.getName());
        assertInstanceOf(e.getNameIdentifier(), RPsiLowerSymbol.class);
        assertEquals("string => reactElement", e.getSignature().getText());
        assertEquals("%identity", e.getExternalName());
    }

    @Test
    public void test_array() {
        RPsiExternal e = firstOfType(parseCode("external array: array<reactElement> => reactElement = \"%identity\""), RPsiExternal.class);

        assertEquals("array", e.getName());
        assertEquals("array<reactElement> => reactElement", e.getSignature().getText());
        assertEquals("%identity", e.getExternalName());
    }

    @Test
    public void test_operator2() {
        RPsiExternal e = firstOfType(parseCode("external \\\"<>\": ('a, 'a) => bool = \"%notequal\""), RPsiExternal.class);

        assertEquals("\"<>\"", e.getName());
        assertEquals("('a, 'a) => bool", e.getSignature().getText());
        assertEquals("%notequal", e.getExternalName());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/460
    @Test
    public void test_GH_460_keyword_identifiers() {
        RPsiExternal e1 = firstOfType(parseCode("external land: (int,int)=>int = \"%andint\""), RPsiExternal.class);
        assertEquals("land", e1.getName());
        RPsiExternal e2 = firstOfType(parseCode("external lor: (int,int)=>int = \"%orint\""), RPsiExternal.class);
        assertEquals("lor", e2.getName());
        RPsiExternal e3 = firstOfType(parseCode("external lxor: (int,int)=>int = \"%xorint\""), RPsiExternal.class);
        assertEquals("lxor", e3.getName());
        RPsiExternal e4 = firstOfType(parseCode("external lsl: (int,int)=>int = \"%lslint\""), RPsiExternal.class);
        assertEquals("lsl", e4.getName());
        RPsiExternal e5 = firstOfType(parseCode("external lsr: (int,int)=>int = \"%lsrint\""), RPsiExternal.class);
        assertEquals("lsr", e5.getName());
        RPsiExternal e6 = firstOfType(parseCode("external asr: (int,int)=>int = \"%asrint\""), RPsiExternal.class);
        assertEquals("asr", e6.getName());
    }

    @Test
    public void test_inline_record() {
        RPsiExternal e = firstOfType(parseCode("external f: { a: int, b: string } => unit = \"f\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("f", e.getName());
        assertEquals("f", e.getExternalName());
        assertTrue(e.isFunction());
        assertEquals("{ a: int, b: string } => unit", e.getSignature().getText());

        RPsiRecord record = PsiTreeUtil.findChildOfType(e.getSignature(), RPsiRecord.class);
        assertNotNull(record);
        List<RPsiRecordField> fields = record.getFields();
        assertSize(2, fields);
        assertEquals("a", fields.get(0).getName());
        assertEquals("int", fields.get(0).getSignature().asText(getLangProps()));
        assertEquals("b", fields.get(1).getName());
        assertEquals("string", fields.get(1).getSignature().asText(getLangProps()));
    }

    @Test
    public void test_inline_record_parenthesized() {
        RPsiExternal e = firstOfType(parseCode("external f: ({ a: int, b: string }) => unit = \"f\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("f", e.getName());
        assertEquals("f", e.getExternalName());
        assertTrue(e.isFunction());
        assertEquals("({ a: int, b: string }) => unit", e.getSignature().getText());

        RPsiRecord record = PsiTreeUtil.findChildOfType(e.getSignature(), RPsiRecord.class);
        assertNotNull(record);
        assertSize(2, record.getFields());
    }

    @Test
    public void test_inline_record_named_param() {
        RPsiExternal e = firstOfType(parseCode("external f: (~x: { a: int, b: string }) => unit = \"f\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("f", e.getName());
        assertEquals("f", e.getExternalName());
        assertTrue(e.isFunction());
        assertEquals("(~x: { a: int, b: string }) => unit", e.getSignature().getText());

        RPsiRecord record = PsiTreeUtil.findChildOfType(e.getSignature(), RPsiRecord.class);
        assertNotNull(record);
        List<RPsiRecordField> fields = record.getFields();
        assertSize(2, fields);
        assertEquals("a", fields.get(0).getName());
        assertEquals("int", fields.get(0).getSignature().asText(getLangProps()));
        assertEquals("b", fields.get(1).getName());
        assertEquals("string", fields.get(1).getSignature().asText(getLangProps()));
    }

    @Test
    public void test_inline_record_return_type() {
        RPsiExternal e = firstOfType(parseCode("external f: int => { a: int, b: string } = \"f\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("f", e.getName());
        assertEquals("f", e.getExternalName());
        assertTrue(e.isFunction());
        assertEquals("int => { a: int, b: string }", e.getSignature().getText());

        RPsiRecord record = PsiTreeUtil.findChildOfType(e.getSignature(), RPsiRecord.class);
        assertNotNull(record);
        assertSize(2, record.getFields());
    }

    @Test
    public void test_inline_record_optional_and_spread() {
        RPsiExternal e = firstOfType(parseCode("external f: { ...base, a: int, b?: string } => { c: float } = \"f\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("f", e.getName());
        assertEquals("f", e.getExternalName());
        assertTrue(e.isFunction());
        assertEquals("{ ...base, a: int, b?: string } => { c: float }", e.getSignature().getText());

        List<RPsiRecord> records = new ArrayList<>(PsiTreeUtil.findChildrenOfType(e.getSignature(), RPsiRecord.class));
        assertSize(2, records);
        List<RPsiMixinField> mixins = ORUtil.findImmediateChildrenOfClass(records.get(0), RPsiMixinField.class);
        assertSize(1, mixins);
        assertEquals("...base", mixins.get(0).getText());
        assertSize(2, records.get(0).getFields());
        assertEquals("a", records.get(0).getFields().get(0).getName());
        assertEquals("b", records.get(0).getFields().get(1).getName());
        assertEquals("string", records.get(0).getFields().get(1).getSignature().asText(getLangProps()));

        assertSize(1, records.get(1).getFields());
        assertEquals("c", records.get(1).getFields().get(0).getName());
        assertEquals("float", records.get(1).getFields().get(0).getSignature().asText(getLangProps()));
    }

    @Test
    public void test_inline_record_value() {
        RPsiExternal e = firstOfType(parseCode("external v: { a: int, b: string } = \"v\""), RPsiExternal.class);
        assertNoParserError(e);

        assertEquals("v", e.getName());
        assertEquals("v", e.getExternalName());
        assertFalse(e.isFunction());
        assertEquals("{ a: int, b: string }", e.getSignature().getText());

        RPsiRecord record = PsiTreeUtil.findChildOfType(e.getSignature(), RPsiRecord.class);
        assertNotNull(record);
        assertSize(2, record.getFields());
    }

    @Test
    public void test_import_attributes_with_type() {
        var file = parseCode("""
                @module("./data.json", {with: {type: "json"}})
                external data: JSON.t = "default"
                """);
        assertNoParserError(file);

        RPsiAnnotation ann = firstOfType(file, RPsiAnnotation.class);
        assertNotNull(ann);
        assertEquals("@module", ann.getName());

        assertEmpty(PsiTreeUtil.findChildrenOfType(file, RPsiType.class));

        RPsiExternal e = firstOfType(file, RPsiExternal.class);
        assertNotNull(e);
        assertEquals("data", e.getName());
        assertEquals("JSON.t", e.getSignature().getText());
        assertEquals("default", e.getExternalName());
    }

    @Test
    public void test_import_attributes_with_type_underscore() {
        var file = parseCode("""
                @module("./data.json", {with: {type_: "json"}})
                external data: JSON.t = "default"
                """);
        assertNoParserError(file);

        RPsiAnnotation ann = firstOfType(file, RPsiAnnotation.class);
        assertNotNull(ann);
        assertEquals("@module", ann.getName());

        RPsiExternal e = firstOfType(file, RPsiExternal.class);
        assertNotNull(e);
        assertEquals("data", e.getName());
        assertEquals("JSON.t", e.getSignature().getText());
        assertEquals("default", e.getExternalName());
    }

    @Test
    public void test_import_attributes_multiple() {
        var file = parseCode("""
                @module("./styles.css", {with: {type: "css"}})
                external styles: {..} = "default"
                @module("./config.json", {with: {type: "json"}})
                external config: { port: int } = "default"
                """);
        assertNoParserError(file);

        assertEmpty(PsiTreeUtil.findChildrenOfType(file, RPsiType.class));

        List<RPsiAnnotation> annotations = new ArrayList<>(PsiTreeUtil.findChildrenOfType(file, RPsiAnnotation.class));
        assertSize(2, annotations);
        assertEquals("@module", annotations.get(0).getName());
        assertEquals("@module", annotations.get(1).getName());

        List<RPsiExternal> externals = new ArrayList<>(PsiTreeUtil.findChildrenOfType(file, RPsiExternal.class));
        assertSize(2, externals);
        assertEquals("styles", externals.get(0).getName());
        assertEquals("default", externals.get(0).getExternalName());
        assertEquals("config", externals.get(1).getName());
        assertEquals("default", externals.get(1).getExternalName());
    }
}
