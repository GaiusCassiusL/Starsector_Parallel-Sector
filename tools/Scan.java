import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.util.*;
import java.util.jar.*;
import java.security.*;
import java.nio.file.*;
import java.io.*;

// Offline inventory. Does not load, initialize or extract the scanned classes.
public class Scan {
    public static void main(String[] args) throws Exception {
        var cf = ClassFile.of();
        var digest = MessageDigest.getInstance("SHA-256");
        try (var index = Files.newBufferedWriter(Path.of("classes.tsv"));
             var calls = Files.newBufferedWriter(Path.of("calls.tsv"))) {
            for (String file : args) try (var jar = new JarFile(file)) {
                for (var entry : Collections.list(jar.entries())) {
                    if (!entry.getName().endsWith(".class")) continue;
                    byte[] bytes;
                    try (var in = jar.getInputStream(entry)) { bytes = in.readAllBytes(); }
                    var c = cf.parse(bytes);
                    String owner = c.thisClass().asInternalName();
                    index.write(Path.of(file).getFileName()+"\t"+owner+"\t"+HexFormat.of().formatHex(digest.digest(bytes))+"\t"+c.majorVersion()+"\t"+c.superclass().map(k->k.asInternalName()).orElse("")+"\t"+c.interfaces().stream().map(k->k.asInternalName()).toList()+"\n");
                    for (var m : c.methods()) {
                        if (m.code().isEmpty()) continue;
                        String caller = owner+"."+m.methodName().stringValue()+"\t"+m.methodType().stringValue();
                        if ((m.flags().flagsMask()&32)!=0) calls.write(caller+"\tsynchronized\n");
                        for (var element : m.code().get()) {
                            if (element instanceof InvokeInstruction i) calls.write(caller+"\t"+i.owner().asInternalName()+"."+i.name().stringValue()+"\t"+i.type().stringValue()+"\n");
                            if (element instanceof MonitorInstruction i) calls.write(caller+"\t"+i.opcode()+"\n");
                        }
                    }
                }
            }
        }
    }
}
