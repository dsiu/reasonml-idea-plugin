package com.reason.ide.completion;

import com.reason.comp.*;
import com.reason.ide.*;
import org.jetbrains.annotations.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

import java.util.*;

@SuppressWarnings("ConstantConditions")
@RunWith(JUnit4.class)
public class Jsx4PropertyCompletion_RES_Test extends ORBasePlatformTestCase {
    @Override
    protected @NotNull String getTestDataPath() {
        return "src/test/testData/com/reason/lang";
    }

    @Test
    public void test_div() {
        myFixture.configureByFiles("jsxDOMU.res");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4}}"));

        configureCode("A.res", "let _ = <div <caret>>");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "ariaCurrent", "className", "dataTestId", "onClick");
        assertSize(6, completions);
    }

    @Test
    public void test_div_used_names() {
        myFixture.configureByFiles("jsxDOMU.res");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4}}"));

        configureCode("A.res", "let _ = <div ariaCurrent='x' className='x' <caret>>");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "dataTestId", "onClick");
        assertSize(4, completions);
    }

    @Test
    public void test_jsx_component_let() {
        myFixture.configureByFiles("pervasives.ml");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4}}"));
        configureCode("Component.res", "@jsx.component let make = (~name, ~onClose=?) => <div/>");
        configureCode("A.res", "let _ = <Component <caret>>");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "name", "onClose");
        assertSize(4, completions);
    }

    @Test
    public void test_jsx_component_dotted() {
        myFixture.configureByFiles("pervasives.ml");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4}}"));
        configureCode("Sidebar.res", "module Provider = { @jsx.component let make = (~open_, ~children) => <div/> }");
        configureCode("A.res", "let _ = <Sidebar.Provider <caret> />");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "open_");
        assertSize(3, completions);
    }

    @Test
    public void test_jsx_component_generic() {
        myFixture.configureByFiles("pervasives.ml");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4}}"));
        configureCode("Comp.res", "@jsx.component let make = (~value, ~label=?) => <div/>");
        configureCode("A.res", "let _ = <Comp<int> <caret> />");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "value", "label");
        assertSize(4, completions);
    }

    @Test
    public void test_jsx_preserve_mode() {
        myFixture.configureByFiles("jsxDOMU.res");
        myFixture.configureByText(ORConstants.RESCRIPT_CONFIG_FILENAME, toJson("{'name': 'foo', 'jsx': {'version': 4, 'preserve': true}}"));
        configureCode("Component.res", "@jsx.component let make = (~title) => <div/>");
        configureCode("A.res", "let _ = <div <caret>>");

        myFixture.completeBasic();

        List<String> completions = myFixture.getLookupElementStrings();
        assertContainsElements(completions, "key", "ref", "ariaCurrent", "className", "dataTestId", "onClick");
        assertSize(6, completions);
    }
}
