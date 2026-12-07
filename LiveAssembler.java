package mars.venus.live;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import mars.ErrorList;
import mars.ErrorMessage;
import mars.Globals;
import mars.MIPSprogram;
import mars.ProcessingException;
import mars.Settings;
import mars.mips.hardware.MemoryConfigurations;
import mars.util.FilenameFinder;

/** Runs one assembly in a child JVM. The lead file comes from stdin. */
public final class LiveAssembler {
    static final int RESPONSE_MAGIC = 0x4D4C4301; // "MLC" and a binary protocol version

    private LiveAssembler() {}

    static ProcessBuilder command(File file, boolean saved) {
        Settings settings = Globals.getSettings();
        String exe = File.separatorChar == '\\' ? "java.exe" : "java";
        String java = new File(new File(System.getProperty("java.home"), "bin"), exe).getPath();
        List<String> command = new ArrayList<>(Arrays.asList(java, "-Xmx256m",
                "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"),
                LiveAssembler.class.getName(), file.getAbsolutePath(),
                MemoryConfigurations.getCurrentConfiguration().getConfigurationIdentifier()));
        if (saved && settings.getBooleanSetting(Settings.ASSEMBLE_ALL_ENABLED)) command.add("--directory");
        if (!settings.getBooleanSetting(Settings.EXTENDED_ASSEMBLER_ENABLED)) command.add("--basic");
        if (settings.getBooleanSetting(Settings.WARNINGS_ARE_ERRORS)) command.add("--warnings-as-errors");
        if (settings.getBooleanSetting(Settings.BARE_MACHINE_ENABLED)) command.add("--bare");
        if (settings.getBooleanSetting(Settings.DELAYED_BRANCHING_ENABLED)) command.add("--delayed");
        if (settings.getBooleanSetting(Settings.SELF_MODIFYING_CODE_ENABLED)) command.add("--self-modifying");
        String handler = settings.getExceptionHandler();
        if (settings.getBooleanSetting(Settings.EXCEPTION_HANDLER_ENABLED) && handler != null && !handler.isEmpty()) {
            command.add("--handler");
            command.add(handler);
        }
        return new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT);
    }

    public static void main(String[] args) throws IOException {
        // Keep MARS's ordinary console output outside the diagnostics stream.
        DataOutputStream response = new DataOutputStream(new BufferedOutputStream(System.out));
        System.setOut(System.err);
        File active = new File(args[0]).getAbsoluteFile();
        List<String> options = Arrays.asList(args).subList(2, args.length);
        Globals.initialize(false);
        Settings settings = Globals.getSettings();
        settings.setBooleanSettingNonPersistent(Settings.BARE_MACHINE_ENABLED, options.contains("--bare"));
        settings.setBooleanSettingNonPersistent(Settings.DELAYED_BRANCHING_ENABLED, options.contains("--delayed"));
        settings.setBooleanSettingNonPersistent(Settings.SELF_MODIFYING_CODE_ENABLED, options.contains("--self-modifying"));
        MemoryConfigurations.setCurrentConfiguration(MemoryConfigurations.getConfigurationByName(args[1]));
        final String text = readEditorText();
        MIPSprogram program = new MIPSprogram() {
            @Override protected BufferedReader openSource(String filename) {
                return new BufferedReader(new StringReader(text));
            }
        };
        Globals.program = program;
        ArrayList<String> files = new ArrayList<>();
        if (options.contains("--directory")) {
            for (Object entry : FilenameFinder.getFilenameList(active.getParent(), Globals.fileExtensions)) {
                if (!new File((String) entry).equals(active)) files.add((String) entry);
            }
        }
        files.add(0, active.getPath());
        int handlerIndex = options.indexOf("--handler");
        String handler = handlerIndex < 0 ? null : options.get(handlerIndex + 1);
        boolean asErrors = options.contains("--warnings-as-errors");
        ErrorList messages;
        try {
            ArrayList programs = program.prepareFilesForAssembly(files, active.getPath(), handler);
            messages = program.assemble(programs, !options.contains("--basic"), asErrors);
        } catch (ProcessingException e) {
            messages = e.errors();
        }

        Set<Diagnostic> unique = new LinkedHashSet<>();
        for (Object entry : messages.getErrorMessages()) {
            ErrorMessage error = (ErrorMessage) entry;
            String name = error.getFilename();
            if (name == null) name = "";
            boolean local = !name.isEmpty() && active.toPath().normalize().equals(
                    new File(name).getAbsoluteFile().toPath().normalize());
            String message = error.getMessage();
            String history = error.getMacroExpansionHistory();
            if (!history.isEmpty()) message += " (macro expansion " + history + error.getLine() + ")";
            if (asErrors && error.isWarning()) message += " (warning treated as an error)";
            unique.add(new Diagnostic(local, error.isWarning() && !asErrors, name, error.getLine(),
                    error.getPosition(), message));
        }
        response.writeInt(RESPONSE_MAGIC);
        response.writeInt(unique.size());
        for (Diagnostic diagnostic : unique) diagnostic.write(response);
        response.flush();
    }

    private static String readEditorText() throws IOException {
        StringBuilder text = new StringBuilder();
        try (Reader in = new InputStreamReader(System.in, StandardCharsets.UTF_8)) {
            char[] chunk = new char[8192];
            int read;
            while ((read = in.read(chunk)) != -1) text.append(chunk, 0, read);
        }
        return text.toString();
    }
}
