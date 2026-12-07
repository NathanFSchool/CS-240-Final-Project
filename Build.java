import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.spi.ToolProvider;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Rebuild with the JDK by running "java Build.java" from the project folder. */
class Build {
    public static void main(String[] args) throws Exception {
        Path base = Paths.get("upstream", "Mars4_5.jar");
        Path source = Paths.get("src");
        if (!Files.isRegularFile(base) || !Files.isDirectory(source)) {
            throw new IOException("Open a terminal in the extracted project folder.");
        }
        Path stage = Files.createTempDirectory(Paths.get("."), "mars-build-");
        try {
            Path classes = Files.createDirectory(stage.resolve("classes"));
            List<String> options = new ArrayList<>();
            if (Files.isRegularFile(Paths.get(System.getProperty("java.home"), "lib", "ct.sym"))) {
                options.addAll(Arrays.asList("--release", "8"));
            } else {
                options.addAll(Arrays.asList("-source", "8", "-target", "8"));
            }
            options.addAll(Arrays.asList("-Xlint:-options", "-encoding", "UTF-8",
                    "-classpath", base.toString(), "-sourcepath", source.toString(), "-d", classes.toString()));
            try (Stream<Path> files = Files.walk(source)) {
                files.filter(p -> p.toString().endsWith(".java")).sorted().map(Path::toString).forEach(options::add);
            }
            runTool("javac", options);
            Path jar = stage.resolve("MARS-Live.jar");
            Files.copy(base, jar);
            runTool("jar", Arrays.asList("uf", jar.toString(), "-C", classes.toString(), ".", "-C", source.toString(), "."));
            Files.move(jar, Paths.get("MARS-Live.jar"), StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Built MARS-Live.jar");
        } finally {
            List<Path> cleanup;
            try (Stream<Path> paths = Files.walk(stage)) {
                cleanup = paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            }
            for (Path path : cleanup) Files.deleteIfExists(path);
        }
    }

    private static void runTool(String name, List<String> arguments) throws IOException {
        ToolProvider tool = ToolProvider.findFirst(name)
                .orElseThrow(() -> new IOException("Use a full JDK with " + name + " installed."));
        int exit = tool.run(System.out, System.err, arguments.toArray(new String[0]));
        if (exit != 0) throw new IOException(name + " failed with exit code " + exit);
    }
}
