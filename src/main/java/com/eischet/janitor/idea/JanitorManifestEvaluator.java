package com.eischet.janitor.idea;

import com.eischet.janitor.api.JanitorRuntime;
import com.eischet.janitor.api.JanitorScriptProcess;
import com.eischet.janitor.api.errors.compiler.JanitorCompilerException;
import com.eischet.janitor.api.errors.runtime.JanitorRuntimeException;
import com.eischet.janitor.api.types.JanitorObject;
import com.eischet.janitor.api.types.builtin.JMap;
import com.eischet.janitor.api.types.builtin.JNull;
import com.eischet.janitor.api.types.functions.JCallArgs;
import com.eischet.janitor.runtime.BaseRuntime;
import com.github.eischet.janitoridea.janitor.IdeScriptingEnvironment;
import com.intellij.openapi.project.Project;
import org.intellij.lang.annotations.Language;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public final class JanitorManifestEvaluator {
    private JanitorManifestEvaluator() {
    }

    public static @NotNull JMap evaluateManifest(final @NotNull Project project,
                                                 final @Language("Janitor") @NotNull String source,
                                                 final @NotNull Consumer<String> warnSink)
        throws JanitorCompilerException, JanitorRuntimeException {

        final IdeScriptingEnvironment env = new IdeScriptingEnvironment(project, message -> {
            warnSink.accept(message);
            return kotlin.Unit.INSTANCE;
        });
        final JanitorRuntime runtime = new BaseRuntime(env) {
            @Override
            public JanitorObject print(JanitorScriptProcess process, JCallArgs args) {
                return JNull.NULL;
            }
        };

        final JanitorObject result = runtime.compile("manifest", source).run(runtime);
        if (result instanceof JMap map) {
            return map;
        }
        throw new IllegalStateException("Manifest script must return a map, got " + result.janitorClassName());
    }
}
