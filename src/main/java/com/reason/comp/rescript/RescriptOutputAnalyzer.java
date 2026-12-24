package com.reason.comp.rescript;

import com.reason.comp.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

// See tests for error messages patterns
public class RescriptOutputAnalyzer extends ORCompilerOutputAnalyzer {
    private static final Log LOG = Log.create("rescript.output");

    enum OutputState {
        unknown,
        //
        fileLocation,
        errorMessage,
        warningMessage,
        //
        syntaxError,
        syntaxErrorLocation,
        syntaxErrorSourceCode,
        syntaxErrorMessage
    }

    private @NotNull OutputState myCurrentState = OutputState.unknown;
    private boolean myCurrentIsError = true;

    @Override
    public void onTextAvailable(@NotNull String line) {
        // FAILED: src/NotGood.cmj  ||  Incremental build failed.  ||  Error in ...
        //   -> Reset the state and info, starts a new analysis
        if (line.startsWith("FAILED:") || line.startsWith("Incremental build failed.") || line.startsWith("Error in ")) {
            myCurrentState = OutputState.unknown;
            myCurrentInfo = null;
        }
        // Syntax error  ||  We've found a bug for you  ||  Warning number N
        //   -> Reset diagnostic state on every new block header without requiring FAILED:
        else if (line.startsWith("  Syntax error") || line.startsWith("  We've found a bug") || line.startsWith("  Warning number")) {
            myCurrentState = OutputState.syntaxError;
            myCurrentInfo = null;
            myCurrentIsError = !line.startsWith("  Warning number") || line.contains("(configured as error)");
        }
        //
        else if (line.startsWith("File") && (myCurrentState == OutputState.unknown || myCurrentState == OutputState.errorMessage || myCurrentState == OutputState.warningMessage || myCurrentState == OutputState.syntaxErrorMessage)) {
            myCurrentInfo = extractExtendedFilePositions(LOG, line);
            myCurrentState = OutputState.fileLocation;
        } else if (line.startsWith("Error") && myCurrentState == OutputState.fileLocation) {
            if (myCurrentInfo != null) {
                myCurrentInfo.isError = line.startsWith("Error:"); // else Error (warning xx):
                int pos = line.indexOf(':');
                myCurrentInfo.message = pos > 0 ? line.substring(pos + 1).trim() : "";
            }
            myCurrentState = OutputState.errorMessage;
        } else if (line.startsWith("Warning") && myCurrentState == OutputState.fileLocation) {
            if (myCurrentInfo != null) {
                myCurrentInfo.isError = false;
                int pos = line.indexOf(':');
                myCurrentInfo.message = pos > 0 ? line.substring(pos + 1).trim() : "";
            }
            myCurrentState = OutputState.warningMessage;
        } else if (myCurrentState == OutputState.syntaxError) {
            myCurrentInfo = extractSyntaxErrorFilePosition(LOG, line);
            if (myCurrentInfo != null) {
                myCurrentInfo.isError = myCurrentIsError;
            }
            myCurrentState = OutputState.syntaxErrorLocation;
        } else if (line.startsWith(" ") && myCurrentState == OutputState.errorMessage) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && myCurrentInfo != null) {
                myCurrentInfo.message += " " + trimmed;
            }
        } else if (myCurrentState == OutputState.syntaxErrorMessage) {
            if (line.startsWith("Process finished") || line.startsWith("rescript:")) {
                myCurrentState = OutputState.unknown;
                myCurrentInfo = null;
            } else {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && myCurrentInfo != null) {
                    myCurrentInfo.message += (myCurrentInfo.message.isEmpty() ? "" : " ") + trimmed;
                }
            }
        } else if (line.trim().isEmpty() && myCurrentState == OutputState.syntaxErrorLocation) {
            myCurrentState = OutputState.syntaxErrorSourceCode;
        } else if (line.trim().isEmpty() && myCurrentState == OutputState.syntaxErrorSourceCode) {
            myCurrentState = OutputState.syntaxErrorMessage;
        }
    }
}
