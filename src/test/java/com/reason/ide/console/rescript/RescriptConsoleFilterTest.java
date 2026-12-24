package com.reason.ide.console.rescript;


import com.intellij.execution.filters.*;
import com.intellij.openapi.project.*;
import com.intellij.testFramework.fixtures.*;
import org.jetbrains.annotations.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

@SuppressWarnings("ConstantConditions")
@RunWith(JUnit4.class)
public class RescriptConsoleFilterTest extends BasePlatformTestCase {
    @Test
    public void test_line_01() {
        String line = "File \"C:\\dev\\src\\MyFile.re\", line 234, characters 10-11:\n";

        MemoryRescriptConsoleFilter filter = new MemoryRescriptConsoleFilter(myFixture.getProject());
        Filter.Result result = filter.applyFilter(line, line.length());

        Filter.ResultItem resultItem = result.getResultItems().get(0);
        assertEquals(6, resultItem.getHighlightStartOffset());
        assertEquals(26, resultItem.getHighlightEndOffset());
        assertEquals("C:\\dev\\src\\MyFile.re", filter.lastFilePath);
        assertEquals(233, filter.lastLine);
        assertEquals(10, filter.lastColumn);
    }

    @Test
    public void test_v12_single_column_warning() {
        String line = "  /project/src/Warn.res:1:13\n";

        MemoryRescriptConsoleFilter filter = new MemoryRescriptConsoleFilter(myFixture.getProject());
        Filter.Result result = filter.applyFilter(line, line.length());

        assertNotNull(result);
        Filter.ResultItem resultItem = result.getResultItems().get(0);
        assertEquals(2, resultItem.getHighlightStartOffset());
        assertEquals(23, resultItem.getHighlightEndOffset());
        assertEquals("/project/src/Warn.res", filter.lastFilePath);
        assertEquals(0, filter.lastLine);
        assertEquals(12, filter.lastColumn);
    }

    @Test
    public void test_v12_same_line_range() {
        String line = "  /project/src/TypeErr.res:1:14-20\n";

        MemoryRescriptConsoleFilter filter = new MemoryRescriptConsoleFilter(myFixture.getProject());
        Filter.Result result = filter.applyFilter(line, line.length());

        assertNotNull(result);
        Filter.ResultItem resultItem = result.getResultItems().get(0);
        assertEquals(2, resultItem.getHighlightStartOffset());
        assertEquals(26, resultItem.getHighlightEndOffset());
        assertEquals("/project/src/TypeErr.res", filter.lastFilePath);
        assertEquals(0, filter.lastLine);
        assertEquals(13, filter.lastColumn);
    }

    @Test
    public void test_v12_multiline_range() {
        String line = "  /project/src/SynErr.res:1:13-2:0\n";

        MemoryRescriptConsoleFilter filter = new MemoryRescriptConsoleFilter(myFixture.getProject());
        Filter.Result result = filter.applyFilter(line, line.length());

        assertNotNull(result);
        Filter.ResultItem resultItem = result.getResultItems().get(0);
        assertEquals(2, resultItem.getHighlightStartOffset());
        assertEquals(25, resultItem.getHighlightEndOffset());
        assertEquals("/project/src/SynErr.res", filter.lastFilePath);
        assertEquals(0, filter.lastLine);
        assertEquals(12, filter.lastColumn);
    }

    static class MemoryRescriptConsoleFilter extends RescriptConsoleFilter {
        String lastFilePath;
        int lastLine = -1;
        int lastColumn = -1;

        public MemoryRescriptConsoleFilter(@NotNull Project project) {
            super(project);
        }

        @Override
        protected @Nullable OpenFileHyperlinkInfo getHyperlinkInfo(String filePath, int documentLine, int documentColumn) {
            lastFilePath = filePath;
            lastLine = documentLine;
            lastColumn = documentColumn;
            return null;
        }
    }
}
