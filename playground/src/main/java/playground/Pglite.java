package playground;

import org.teavm.interop.Async;
import org.teavm.interop.AsyncCallback;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

/**
 * Runs SQL in PGlite through {@code globalThis.pgenSql(kind, sql)}, which the page defines: a Promise of the result as
 * JSON text. PGlite only answers asynchronously; {@link #sql} blocks the calling TeaVM thread until the Promise
 * settles, so that the generator, which reads its database synchronously, runs unchanged.
 */
public final class Pglite {
    private Pglite() {
    }

    @JSFunctor
    public interface StringCallback extends JSObject {
        void call(String value);
    }

    /**
     * {@code kind} "exec": runs the statements, returns "[]"; "query": returns the rows as a JSON array of objects.
     * Throws {@link IllegalStateException} with the database's message on an error. Only on a TeaVM thread.
     */
    @Async
    public static native String sql(String kind, String sql);

    private static void sql(String kind, String sql, AsyncCallback<String> callback) {
        callSql(kind, sql, callback::complete, error -> callback.error(new IllegalStateException(error)));
    }

    // TeaVM renames the parameters when it obfuscates: the script's own names must not be short, so that they can't
    // clash with them.
    @JSBody(params = {"kind", "sql", "ok", "fail"}, script = ""
            + "Promise.resolve().then(function () { return globalThis.pgenSql(kind, sql); })"
            + ".then(ok, function (pgenError) { fail(String(pgenError && pgenError.message || pgenError)); });")
    private static native void callSql(String kind, String sql, StringCallback ok, StringCallback fail);
}
