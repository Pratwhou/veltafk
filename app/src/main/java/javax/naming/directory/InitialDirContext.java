package javax.naming.directory;

import java.util.Hashtable;

/**
 * Lightweight Android compatibility shim for MCProtocolLib's NettyHelper static initializer.
 * SRV resolution is disabled via BuiltinFlags.ATTEMPT_SRV_RESOLVE = false on Android.
 */
public class InitialDirContext implements DirContext {
    public InitialDirContext() {}

    public InitialDirContext(Hashtable<?, ?> environment) {}

    @Override
    public Attributes getAttributes(String name, String[] attrIds) {
        return attrID -> null;
    }
}
