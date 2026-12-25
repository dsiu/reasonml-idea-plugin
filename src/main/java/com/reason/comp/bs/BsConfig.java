package com.reason.comp.bs;

import org.jetbrains.annotations.*;

import java.util.*;

public class BsConfig {
    private final String myName;
    private final String myNamespace;
    private final String myJsxVersion;
    private final String myJsxMode;
    private final String myJsxModule;
    private final boolean myJsxPreserve;
    private final boolean myUncurried;
    private final String myWarningsNumber;
    private final String myWarningsError;
    private final String mySuffix;
    private final String myExternalStdlib;
    private final Set<String> myExternals = new HashSet<>();
    private final Set<String> mySources = new HashSet<>();
    private final Set<String> myDevSources = new HashSet<>();
    private final Set<String> myDeps = new HashSet<>();
    private final Set<String> myDevDeps = new HashSet<>();
    private final Set<String> myPinnedDeps = new HashSet<>();
    private final Set<String> myBscFlags = new LinkedHashSet<>();
    private final Set<String> myOpenedDeps = new HashSet<>();
    private final Map<String, Boolean> myExperimentalFeatures = new HashMap<>();
    private final String[] myPpx;
    private boolean myUseExternalAsSource = false;

    BsConfig(@NotNull String name, @Nullable String namespace, @Nullable Set<String> sources,
             @Nullable Set<String> devSources, @Nullable Set<String> externals, @Nullable Set<String> deps,
             @NotNull Set<String> bscFlags, @Nullable List<String> ppx,
             @Nullable String jsxVersion, @Nullable String jsxMode, boolean uncurried) {
        this(name, namespace, sources, devSources, externals, deps, null, bscFlags, ppx,
                jsxVersion, jsxMode, null, false, uncurried, null, null, null, null, null);
    }

    BsConfig(@NotNull String name, @Nullable String namespace, @Nullable Set<String> sources,
             @Nullable Set<String> devSources, @Nullable Set<String> externals, @Nullable Set<String> deps,
             @Nullable Set<String> devDeps, @NotNull Set<String> bscFlags, @Nullable List<String> ppx,
             @Nullable String jsxVersion, @Nullable String jsxMode, @Nullable String jsxModule,
             boolean jsxPreserve, boolean uncurried, @Nullable Map<String, Boolean> experimentalFeatures,
             @Nullable String warningsNumber, @Nullable String warningsError,
             @Nullable String suffix, @Nullable String externalStdlib) {
        this(name, namespace, sources, devSources, externals, deps, devDeps, null, bscFlags, ppx,
                jsxVersion, jsxMode, jsxModule, jsxPreserve, uncurried, experimentalFeatures,
                warningsNumber, warningsError, suffix, externalStdlib);
    }

    BsConfig(@NotNull String name, @Nullable String namespace, @Nullable Set<String> sources,
             @Nullable Set<String> devSources, @Nullable Set<String> externals, @Nullable Set<String> deps,
             @Nullable Set<String> devDeps, @Nullable Set<String> pinnedDeps, @NotNull Set<String> bscFlags,
             @Nullable List<String> ppx, @Nullable String jsxVersion, @Nullable String jsxMode,
             @Nullable String jsxModule, boolean jsxPreserve, boolean uncurried,
             @Nullable Map<String, Boolean> experimentalFeatures, @Nullable String warningsNumber,
             @Nullable String warningsError, @Nullable String suffix, @Nullable String externalStdlib) {
        myName = name;
        myNamespace = namespace == null ? "" : namespace;
        myJsxVersion = jsxVersion;
        myJsxMode = jsxMode;
        myJsxModule = jsxModule;
        myJsxPreserve = jsxPreserve;
        myUncurried = uncurried;
        myWarningsNumber = warningsNumber;
        myWarningsError = warningsError;
        mySuffix = suffix;
        myExternalStdlib = externalStdlib;
        myPpx = ppx == null ? new String[0] : ppx.toArray(new String[0]);
        if (sources != null) {
            mySources.addAll(sources);
        }
        if (devSources != null) {
            myDevSources.addAll(devSources);
        }
        if (externals != null) {
            myExternals.addAll(externals);
        }
        if (deps != null) {
            myDeps.addAll(deps);
        }
        if (devDeps != null) {
            myDevDeps.addAll(devDeps);
        }
        if (pinnedDeps != null) {
            myPinnedDeps.addAll(pinnedDeps);
        }
        if (experimentalFeatures != null) {
            myExperimentalFeatures.putAll(experimentalFeatures);
        }

        myBscFlags.addAll(bscFlags);
        boolean expectOpenDep = false;
        for (String flag : myBscFlags) {
            if (expectOpenDep) {
                String dependency = flag.trim();
                if (!dependency.isEmpty() && !dependency.startsWith("-")) {
                    myOpenedDeps.add(dependency);
                }
                expectOpenDep = false;
            } else if ("-open".equals(flag)) {
                expectOpenDep = true;
            } else if (flag.startsWith("-open ")) {
                String dependency = flag.substring(6).trim();
                if (!dependency.isEmpty()) {
                    myOpenedDeps.add(dependency);
                }
            }
        }
    }

    public @NotNull String getNamespace() {
        return myNamespace;
    }

    public boolean hasNamespace() {
        return !myNamespace.isEmpty();
    }

    public @NotNull Set<String> getSources() {
        return myUseExternalAsSource ? myExternals : mySources;
    }

    public @NotNull Set<String> getDevSources() {
        return myDevSources;
    }

    public @NotNull String getName() {
        return myName;
    }

    public @NotNull Set<String> getDependencies() {
        return myDeps;
    }

    public void addDependency(@NotNull String dependency) {
        if (!dependency.isEmpty()) {
            myDeps.add(dependency);
        }
    }

    public @NotNull Set<String> getDevDependencies() {
        return myDevDeps;
    }

    public @NotNull Set<String> getPinnedDependencies() {
        return myPinnedDeps;
    }

    public @NotNull Set<String> getBscFlags() {
        return myBscFlags;
    }

    public @NotNull Set<String> getOpenedDeps() {
        return myOpenedDeps;
    }

    public @Nullable String getJsxVersion() {
        return myJsxVersion;
    }

    public @Nullable String getJsxMode() {
        return myJsxMode;
    }

    public @Nullable String getJsxModule() {
        return myJsxModule;
    }

    public boolean isJsxPreserve() {
        return myJsxPreserve;
    }

    public boolean isUncurried() {
        return myUncurried;
    }

    public @NotNull Map<String, Boolean> getExperimentalFeatures() {
        return myExperimentalFeatures;
    }

    public boolean isExperimentalFeatureEnabled(@NotNull String feature) {
        return Boolean.TRUE.equals(myExperimentalFeatures.get(feature));
    }

    public boolean isLetUnwrapEnabled() {
        return isExperimentalFeatureEnabled("LetUnwrap");
    }

    public @Nullable String getWarningsNumber() {
        return myWarningsNumber;
    }

    public @Nullable String getWarningsError() {
        return myWarningsError;
    }

    public @Nullable String getSuffix() {
        return mySuffix;
    }

    public @Nullable String getExternalStdlib() {
        return myExternalStdlib;
    }

    public @NotNull String[] getPpx() {
        return myPpx;
    }

    public void setUseExternalAsSource(boolean useExternalAsSource) {
        myUseExternalAsSource = useExternalAsSource;
    }
}
