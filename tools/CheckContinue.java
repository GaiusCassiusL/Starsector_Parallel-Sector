package benchmark;

import java.nio.file.Path;
import java.util.Objects;
import java.util.prefs.AbstractPreferences;

// Offline fixture. Use existing directories as stand-ins for save slots.
// No calls to the actual user preference store or game save code.
public final class CheckContinue {
    static final class Memory extends AbstractPreferences {
        String value;
        int flushes;
        Memory() { super(null,""); }
        protected String getSpi(String key) { return value; }
        protected void putSpi(String key,String text) { value=text; }
        protected void removeSpi(String key) { value=null; }
        protected void flushSpi() { flushes++; }
        protected void syncSpi() {}
        protected String[] keysSpi() { return new String[]{"continue"}; }
        protected String[] childrenNamesSpi() { return new String[0]; }
        protected void removeNodeSpi() { throw new UnsupportedOperationException(); }
        protected AbstractPreferences childSpi(String name) { throw new UnsupportedOperationException(); }
    }
    static void check(Memory prefs,String expected,int flushes) {
        if (!Objects.equals(expected,prefs.value) || prefs.flushes!=flushes)
            throw new AssertionError("Unexpected Continue value or write");
    }
    public static void main(String[] args) throws Exception {
        var prefs=new Memory();
        Path lab=Path.of("tools").toRealPath();
        String original=Path.of("docs").toRealPath().toString();
        String changed=Path.of("docs/results").toRealPath().toString();
        String save=Path.of("tools/live").toRealPath().toString();
        prefs.value=original;
        var guard=new Trial.ContinueSlot(prefs,lab);
        guard.restore();
        check(prefs,original,0);
        for(int n=1;n<=3;n++) {
            prefs.value=n==2?"tools/live":save;
            guard.restore();
            guard.restore();
            check(prefs,original,n);
        }
        prefs.value=changed;
        guard.restore();
        check(prefs,changed,3);
        prefs.value=save;
        guard.restore();
        check(prefs,changed,4);
        prefs.value=null;
        guard.restore();
        check(prefs,null,4);
        prefs.value=save;
        guard.restore();
        check(prefs,null,5);
        System.out.println("Continue checks passed");
    }
}
