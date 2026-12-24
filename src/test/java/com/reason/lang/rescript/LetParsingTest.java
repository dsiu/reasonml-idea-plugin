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
public class LetParsingTest extends ResParsingTestCase {
    @Test
    public void test_constant() {
        RPsiLet let = firstOfType(parseCode("let x = 1"), RPsiLet.class);

        assertEquals("x", let.getName());
        assertFalse(let.isFunction());
        assertNotNull(first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class)));
    }

    @Test
    public void test_function_let_binding() {
        RPsiLet let = firstOfType(parseCode("let getAttributes = node => { node }"), RPsiLet.class);

        assertTrue(let.isFunction());
        assertNotNull(first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class)));
    }

    @Test
    public void test_unit_function() {
        RPsiLet e = firstOfType(parseCode("let x = () => 1"), RPsiLet.class);

        assertTrue(e.isFunction());
        RPsiFunction function = (RPsiFunction) e.getBinding().getFirstChild();
        assertEquals("1", function.getBody().getText());
    }

    @Test
    public void test_binding() {
        RPsiLet let = firstOfType(parseCode("let x = {\"u\": \"r\", \"l\": \"lr\"}"), RPsiLet.class);

        assertFalse(let.isFunction());
        assertNotNull(first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class)));
    }

    @Test
    public void test_binding_with_jsx() {
        PsiFile file = parseCode("let make = p => { render: x => <div/> }");
        assertSize(1, expressions(file));
    }

    @Test
    public void test_scope_with_some() {
        RPsiLet let = firstOfType(parseCode("let l = p => { switch a { | Some(a) => a\n () | None => () }\n Some(z) }"), RPsiLet.class);

        assertNotNull(first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class)));
    }

    @Test
    public void test_scope_with_LIdent() {
        RPsiLet let = firstOfType(parseCode("let l = (p) => { Js.log(p)\n returnObj }"), RPsiLet.class);

        RPsiLetBinding binding = first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class));
        assertNotNull(binding);
    }

    @Test
    public void test_local_scope() {
        RPsiLet let = firstOfType(parseCode("let x = { let y = 1; y + 3 }"), RPsiLet.class);

        RPsiLetBinding binding = first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class));
        assertNotNull(binding);
        assertNull(PsiTreeUtil.findChildOfType(binding, RPsiRecord.class));
    }

    @Test
    public void test_record() {
        RPsiLet let = firstOfType(parseCode("let typeScale = {one: 1.375, two: 1.0}"), RPsiLet.class);

        RPsiLetBinding binding = first(PsiTreeUtil.findChildrenOfType(let, RPsiLetBinding.class));
        assertNotNull(binding);
        RPsiRecord record = PsiTreeUtil.findChildOfType(binding, RPsiRecord.class);
        assertNotNull(record);
        assertSize(2, record.getFields());
    }

    @Test
    public void test_signature() {
        RPsiLet let = firstOfType(parseCode("let combine: (style, style) => style = (a, b) => { }"), RPsiLet.class);

        assertNoParserError(let);
        assertEquals("(style, style) => style", let.getSignature().getText());
        assertEquals("(a, b) => { }", let.getBinding().getText());
        assertTrue(let.isFunction());
        assertNotNull(PsiTreeUtil.findChildOfType(let, RPsiFunction.class));
    }

    @Test
    public void test_signature_dot() {
        RPsiLet let = firstOfType(parseCode("let x: M1.y => M2.z"), RPsiLet.class);

        assertNull(PsiTreeUtil.findChildOfType(let, RPsiFunction.class));
        assertEquals("M1.y => M2.z", let.getSignature().getText());
        List<RPsiSignatureItem> items = new ArrayList<>(PsiTreeUtil.findChildrenOfType(let.getSignature(), RPsiSignatureItem.class));
        assertEquals("M1.y", items.getFirst().getText());
    }

    @Test
    public void test_signature_JsObject() {
        RPsiLet let = firstOfType(parseCode("let x: {\"a\":string, \"b\":int} => unit"), RPsiLet.class);

        assertEquals("{\"a\":string, \"b\":int} => unit", let.getSignature().getText());
        List<RPsiObjectField> fields = new ArrayList<>(PsiTreeUtil.findChildrenOfType(let, RPsiObjectField.class));
        assertEquals("\"a\":string", fields.getFirst().getText());
        assertEquals("\"b\":int", fields.get(1).getText());
    }

    @Test
    public void test_rec() {
        RPsiLet let = firstOfType(parseCode("let rec lx = x => x + 1"), RPsiLet.class);

        assertTrue(let.isFunction());
        assertEquals("lx", let.getName());
    }

    @Test
    public void test_signatureB() {
        RPsiLet e = firstOfType(parseCode("let watchUrl: (url => unit) => watcherID"), RPsiLet.class);

        assertTrue(e.isFunction());
        assertEquals("watchUrl", e.getName());
        assertEquals("(url => unit) => watcherID", e.getSignature().getText());
    }

    @Test
    public void test_let_and_in_module() {
        FileBase e = parseCode("module M = { let f1 = x => x and f2 = y => y }");
        Collection<PsiNamedElement> es = PsiTreeUtil.findChildrenOfType(e, RPsiLet.class);

        assertSize(2, es);
        assertEquals("f2 = y => y", second(es).getText());
    }

    @Test
    public void test_alias() {
        RPsiLet e = firstOfType(parseCode("let x = M1.M2.y"), RPsiLet.class);

        assertEquals("x", e.getName());
        assertEquals("M1.M2.y", e.getAlias());
    }

    @Test
    public void test_deconstruction() {
        RPsiLet e = firstOfType(parseCode("let (a, b) = x"), RPsiLet.class);

        assertNoParserError(e);
        assertTrue(e.isDeconstruction());
        List<PsiElement> names = e.getDeconstructedElements();
        assertSize(2, names);
        assertEquals("a", names.getFirst().getText());
        assertInstanceOf(names.getFirst(), RPsiLowerName.class);
        assertEquals("b", names.get(1).getText());
        assertInstanceOf(names.get(1), RPsiLowerName.class);
    }

    @Test
    public void test_deconstruction_nested() { // belt_Map offset 2272
        RPsiLet e = firstOfType(parseCode("let ((l, r), b) = Dict.split(~cmp, m.data, x)"), RPsiLet.class);

        assertNoParserError(e);
        assertTrue(e.isDeconstruction());
        List<PsiElement> names = e.getDeconstructedElements();
        assertSize(3, names);
        assertEquals("l", names.getFirst().getText());
        assertInstanceOf(names.getFirst(), RPsiLowerName.class);
        assertEquals("r", names.get(1).getText());
        assertInstanceOf(names.get(1), RPsiLowerName.class);
        assertEquals("b", names.get(2).getText());
        assertInstanceOf(names.get(2), RPsiLowerName.class);
    }

    @Test
    public void test_deconstruction_braces() {
        RPsiLet e = firstOfType(parseCode("let {a, b, _} = x"), RPsiLet.class);

        assertEquals("x", e.getBinding().getText());
        assertTrue(e.isDeconstruction());
        List<PsiElement> names = e.getDeconstructedElements();
        assertSize(2, names);
        assertEquals("a", names.getFirst().getText());
        assertInstanceOf(names.getFirst(), RPsiLowerName.class);
        assertEquals("b", names.get(1).getText());
        assertInstanceOf(names.get(1), RPsiLowerName.class);
    }

    @Test
    public void test_operator() {
        RPsiLet e = firstOfType(parseCode("let \\\"/\": (path<'a, 'b> => 'c, 'd => path<'a, 'b>, 'd) => 'c"), RPsiLet.class);

        assertEquals("\"/\"", e.getName());
        // ORSignature signature = e.getSignature();
        // assertEquals("(path('a, 'b) => 'c, 'd => path('a, 'b), 'd) => 'c",
        // signature.asString(myLanguage));
    }

    @Test
    public void test_function_record() {
        List<RPsiLet> es = ORUtil.findImmediateChildrenOfClass(parseCode("let x = y(M.{i: 1}); let z=2"), RPsiLet.class);

        assertSize(2, es);
        assertNull(PsiTreeUtil.findChildOfType(es.getFirst(), RPsiScopedExpr.class));
        assertEquals("i", PsiTreeUtil.findChildOfType(es.getFirst(), RPsiRecordField.class).getName());
        assertEquals("{i: 1}", PsiTreeUtil.findChildOfType(es.getFirst(), RPsiRecord.class).getText());
    }

    @Test
    public void test_braces() {
        RPsiLet e = firstOfType(parseCode("let x = p => { test ? { call(Some(a)) } : b }"), RPsiLet.class);

        assertEquals("x", e.getName());
        assertTrue(e.isFunction());
        RPsiFunction f = e.getFunction();
        assertEquals("{ test ? { call(Some(a)) } : b }", f.getBody().getText());
    }

    @Test
    public void test_chaining_1() {
        FileBase e = parseCode("""
                let x = cond ? yes : no
                console(. any)
                """);
        assertNoParserError(e);

        RPsiLet l = firstOfType(e, RPsiLet.class);
        RPsiFunctionCall f = firstOfType(e, RPsiFunctionCall.class);

        assertEquals("x", l.getName());
        assertEquals("cond ? yes : no", l.getBinding().getText());
        assertEquals("console", f.getName());
    }

    @Test
    public void test_chaining_call() {
        RPsiLet e = firstOfType(parseCode("let x = Doc.y\n test()"), RPsiLet.class);

        assertEquals("x", e.getName());
        assertEquals("Doc.y", e.getBinding().getText());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/105
    @Test
    public void test_GH_105() {
        RPsiLet e = firstOfType(parseCode("let string = \"x\""), RPsiLet.class);

        assertFalse(e.isFunction());
        assertEquals("string", e.getName());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/105
    @Test
    public void test_GH_105a() {
        RPsiLet e = firstOfType(parseCode("let int = 1"), RPsiLet.class);

        assertFalse(e.isFunction());
        assertEquals("int", e.getName());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/105
    @Test
    public void test_GH_105b() {
        RPsiLet e = firstOfType(parseCode("let bool = 1"), RPsiLet.class);

        assertFalse(e.isFunction());
        assertEquals("bool", e.getName());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/278
    @Test
    public void test_GH_278() {
        RPsiLet e = firstOfType(parseCode("let \\\"\\\\\" = Ext_path.combine"), RPsiLet.class); // let \"//" = ...

        assertEquals("\"\\\\\"", e.getName());
        assertNull(PsiTreeUtil.findChildOfType(e, PsiComment.class));
    }

    @Test
    public void test_exotic_identifier() {
        RPsiLet e = firstOfType(parseCode("let \\\"foo-bar\" = 1"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("\"foo-bar\"", e.getName());
        assertFalse(e.isFunction());
        assertEquals("1", e.getBinding().getText());
    }

    @Test
    public void test_exotic_operator_function() {
        RPsiLet e = firstOfType(parseCode("let \\\"+\" = (a, b) => a + b"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("\"+\"", e.getName());
        assertTrue(e.isFunction());
        RPsiFunction fn = e.getFunction();
        assertSize(2, fn.getParameters());
        assertEquals("a", fn.getParameters().get(0).getName());
        assertEquals("b", fn.getParameters().get(1).getName());
        assertEquals("a + b", fn.getBody().getText());
    }

    @Test
    public void test_exotic_identifier_with_signature_and_keyword() {
        FileBase file = parseCode("""
                let \\"foo-bar": int = 1
                let \\"let" = 42
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(2, lets);
        assertEquals("\"foo-bar\"", lets.get(0).getName());
        assertEquals("int", lets.get(0).getSignature().getText());
        assertEquals("1", lets.get(0).getBinding().getText());
        assertEquals("\"let\"", lets.get(1).getName());
        assertEquals("42", lets.get(1).getBinding().getText());
    }

    @Test
    public void test_let_unwrap_simple() {
        RPsiLet e = firstOfType(parseCode("let? x = getOption()"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("x", e.getName());
        assertFalse(e.isFunction());
        assertEquals("getOption()", e.getBinding().getText());
        assertEmpty(PsiTreeUtil.findChildrenOfType(e, RPsiTernary.class));
    }

    @Test
    public void test_let_unwrap_tuple_deconstruction() {
        RPsiLet e = firstOfType(parseCode("let? (a, b) = pairResult()"), RPsiLet.class);
        assertNoParserError(e);

        assertTrue(e.isDeconstruction());
        List<PsiElement> names = e.getDeconstructedElements();
        assertSize(2, names);
        assertEquals("a", names.get(0).getText());
        assertInstanceOf(names.get(0), RPsiLowerName.class);
        assertEquals("b", names.get(1).getText());
        assertInstanceOf(names.get(1), RPsiLowerName.class);
        assertEquals("pairResult()", e.getBinding().getText());
        assertEmpty(PsiTreeUtil.findChildrenOfType(e, RPsiTernary.class));
    }

    @Test
    public void test_let_unwrap_record_deconstruction() {
        RPsiLet e = firstOfType(parseCode("let? {name, age} = findUser()"), RPsiLet.class);
        assertNoParserError(e);

        assertTrue(e.isDeconstruction());
        List<PsiElement> names = e.getDeconstructedElements();
        assertSize(2, names);
        assertEquals("name", names.get(0).getText());
        assertInstanceOf(names.get(0), RPsiLowerName.class);
        assertEquals("age", names.get(1).getText());
        assertInstanceOf(names.get(1), RPsiLowerName.class);
        assertEquals("findUser()", e.getBinding().getText());
        assertEmpty(PsiTreeUtil.findChildrenOfType(e, RPsiTernary.class));
    }

    @Test
    public void test_let_unwrap_with_signature_and_ternary_rhs() {
        RPsiLet e = firstOfType(parseCode("let? x: int = cond ? Some(1) : None"), RPsiLet.class);
        assertNoParserError(e);

        assertEquals("x", e.getName());
        assertEquals("int", e.getSignature().getText());
        assertEquals("cond ? Some(1) : None", e.getBinding().getText());
        RPsiTernary ternary = PsiTreeUtil.findChildOfType(e.getBinding(), RPsiTernary.class);
        assertNotNull(ternary);
        assertEquals("cond", ternary.getCondition().getText());
    }

    @Test
    public void test_let_unwrap_in_function_body() {
        RPsiLet outer = firstOfType(parseCode("""
                let f = () => {
                  let? x = getOption()
                  let? (a, b) = pairResult(x)
                  let? {name} = findUser(a, b)
                  Some(name)
                }
                """), RPsiLet.class);
        assertNoParserError(outer);

        assertEquals("f", outer.getName());
        assertTrue(outer.isFunction());
        assertEmpty(PsiTreeUtil.findChildrenOfType(outer, RPsiTernary.class));

        List<RPsiLet> innerLets = new ArrayList<>(PsiTreeUtil.findChildrenOfType(outer.getFunction().getBody(), RPsiLet.class));
        assertSize(3, innerLets);
        assertEquals("x", innerLets.get(0).getName());
        assertEquals("getOption()", innerLets.get(0).getBinding().getText());
        assertTrue(innerLets.get(1).isDeconstruction());
        assertSize(2, innerLets.get(1).getDeconstructedElements());
        assertTrue(innerLets.get(2).isDeconstruction());
        assertSize(1, innerLets.get(2).getDeconstructedElements());
        assertEquals("name", innerLets.get(2).getDeconstructedElements().get(0).getText());
    }

    @Test
    public void test_todo_macro() {
        FileBase file = parseCode("""
                let x = %todo
                let f = opt => switch opt {
                | Some(v) => v
                | None => %todo
                }
                let y = 1
                """);
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(3, lets);
        assertEquals("x", lets.get(0).getName());
        assertEquals("f", lets.get(1).getName());
        assertEquals("y", lets.get(2).getName());

        List<RPsiMacro> macros = new ArrayList<>(PsiTreeUtil.findChildrenOfType(file, RPsiMacro.class));
        assertSize(2, macros);
        assertEquals("%todo", macros.get(0).getName());
        assertEquals("%todo", macros.get(1).getName());

        RPsiSwitch sw = PsiTreeUtil.findChildOfType(lets.get(1), RPsiSwitch.class);
        assertNotNull(sw);
        assertSize(2, sw.getPatterns());
    }

    @Test
    public void test_dynamic_import() {
        FileBase file = parseCode("""
                let load = async () => {
                  let fn = await import(MyModule.fn)
                  let p = import(A.B.make)
                  (fn, p)
                }
                """);
        assertNoParserError(file);

        RPsiLet load = firstOfType(file, RPsiLet.class);
        assertEquals("load", load.getName());
        assertTrue(load.isFunction());

        List<RPsiFunctionCall> calls = new ArrayList<>(PsiTreeUtil.findChildrenOfType(load, RPsiFunctionCall.class));
        assertSize(2, calls);
        assertEquals("import", calls.get(0).getName());
        assertSize(1, calls.get(0).getParameters());
        assertEquals("MyModule.fn", calls.get(0).getParameters().get(0).getText());
        assertEquals("import", calls.get(1).getName());
        assertSize(1, calls.get(1).getParameters());
        assertEquals("A.B.make", calls.get(1).getParameters().get(0).getText());
    }

    @Test
    public void test_todo_macro_with_message_and_dotted() {
        FileBase file = parseCode("let a = %todo(\"later\")\nlet b = %a.b\nlet c = 1");
        assertNoParserError(file);

        List<RPsiLet> lets = ORUtil.findImmediateChildrenOfClass(file, RPsiLet.class);
        assertSize(3, lets);
        assertEquals("a", lets.get(0).getName());
        assertEquals("b", lets.get(1).getName());
        assertEquals("c", lets.get(2).getName());
        assertEquals("1", lets.get(2).getBinding().getText());

        List<RPsiMacro> macros = new ArrayList<>(PsiTreeUtil.findChildrenOfType(file, RPsiMacro.class));
        assertSize(2, macros);
        assertEquals("%todo", macros.get(0).getName());
        assertEquals("%todo(\"later\")", macros.get(0).getText());
        assertEquals("%a.b", macros.get(1).getName());
    }
}
