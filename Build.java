import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.jar.*;
import javax.tools.ToolProvider;
import static java.nio.file.Files.*;

public class Build {

    public static void main(String[] args) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null || Runtime.version().feature() < 28)
            throw new IllegalStateException("Use the game JDK 28 or newer");
        Path build = createDirectories(Path.of("build"));
        Path out = createTempDirectory(build, "classes-");
        Path dist = createDirectories(Path.of("dist"));
        List<String> flags = new ArrayList<>(List.of("--release","25","-g:source,lines","-encoding","UTF-8","-d",out.toString()));
        try (var src = walk(Path.of("src"))) {
            src.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> flags.add(p.toString()));
        }
        if (compiler.run(null,null,null,flags.toArray(String[]::new))!=0) throw new IllegalStateException("Compilation failed");
        Path jar = dist.resolve("ParallelSector.jar");
        try (var stream = new JarOutputStream(newOutputStream(jar)); var paths = walk(out)) {
            entry(stream, "META-INF/MANIFEST.MF", ("Manifest-Version: 1.0\r\nPremain-Class: parallelsector.Agent\r\n"+
                "Main-Class: parallelsector.Report\r\nImplementation-Version: 0.5.0\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            entry(stream, "rc10.tsv", readAllBytes(Path.of("rc10.tsv")));
            for (var p : paths.filter(Files::isRegularFile).sorted().toList())
                entry(stream, out.relativize(p).toString().replace('\\','/'),readAllBytes(p));
        }
        for (var config : newDirectoryStream(Path.of("."),"*.properties"))
            copy(config,dist.resolve(config.getFileName()),StandardCopyOption.REPLACE_EXISTING);
        System.out.println(jar+" ("+size(jar)+" bytes)");
    }
    static void entry(JarOutputStream stream,String name,byte[] data) throws IOException {
        var e = new JarEntry(name);
        e.setTimeLocal(LocalDateTime.of(2000,1,1,0,0));
        stream.putNextEntry(e);
        stream.write(data);
        stream.closeEntry();
    }
}
