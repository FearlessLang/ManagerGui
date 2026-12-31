package fearlessPluginProject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Status;
import org.eclipse.ui.statushandlers.StatusManager;
import org.osgi.framework.FrameworkUtil;

import suggest.Api;

/// The manager this plugin was connected to.
/// manager.info, next to the plugins folder holding this plugin, names the program fearlessMessage
/// and the folder of the compiled standard library, with paths that start from the folder of manager.info. The plugin reads the .fearless_out folder of each project, and
/// talks with the manager by running fearlessMessage with one Message (see designs/manager in ZeroToHero).
public final class ManagerLink{
  public record Project(Path folder, String kind){}
  record Answer(boolean applied, String text){}
  private static final Path info= FileLocator.getBundleFileLocation(FrameworkUtil.getBundle(ManagerLink.class)).orElseThrow().toPath().getParent().resolveSibling("manager.info");
  private static final Path fearlessMessage= named("fearlessMessage");
  static final Path baseCache= named("baseCache");
  private static Path named(String key){ return info.resolveSibling((String)Info.parse(info).get(key)).normalize(); }
  static final ExecutorService sends= Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
  /// the registered projects, by name: a project forgotten or changed after the answer of Names is as Metadata says
  static Map<String,Project> projects(){
    var names= Info.obj(Info.parse("the answer of Names", applied("Names")));
    var kinds= Info.lst(Info.parse("the answer of Metadata", applied("Metadata"))).stream().map(Info::obj).collect(Collectors.toMap(p -> path(p.get("path")), p -> (String)p.get("kind")));
    return Stream.of("available", "busy").flatMap(k -> Info.obj(names.get(k)).entrySet().stream()).filter(e -> kinds.containsKey(path(e.getValue())))
      .collect(Collectors.toMap(Map.Entry::getKey, e -> new Project(path(e.getValue()), kinds.get(path(e.getValue())))));
  }
  static boolean upToDate(String alias){
    var a= ask("Packages Name("+alias+")");
    return a.applied() && Info.obj(Info.parse("the answer of Packages", a.text())).get("state").equals("upToDate");
  }
  static Path out(Path folder){ return folder.resolve(".fearless_out"); }
  static List<String> mains(Path folder){
    return infos(out(folder)).flatMap(f -> present(f).stream()).flatMap(info -> Info.obj(Info.obj(Info.parse(info.getKey().toString(), Api.parse(info.getValue()).manifest())).get("mains")).keySet().stream()).toList();
  }
  static Stream<Path> infos(Path out){ return files(out, ".info"); }
  static boolean unfinished(Path out){ return files(out, ".unfinished").findAny().isPresent(); }
  private static Stream<Path> files(Path out, String end){
    if (!Files.isDirectory(out)){ return Stream.of(); }
    try (var files= Files.list(out)){ return files.filter(p -> p.getFileName().toString().endsWith(end) && p.getFileName().toString().startsWith("_")).sorted().toList().stream(); }
    catch (NoSuchFileException e){ return Stream.of(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  /// the error of the last compile, while no file of the project changed after the start of that compile
  static Optional<String> error(Path folder){
    var start= stamp(out(folder).resolve("compile_start.txt"));
    if (start.isEmpty() || changed(folder, start.get())){ return Optional.empty(); }
    return present(out(folder).resolve("last_compile_result.txt")).map(Map.Entry::getValue).filter(t -> !t.startsWith("Accepted ")).map(t -> t.substring(t.indexOf('\n')+1));
  }
  /// the file and its text; none for a file that the manager deleted meanwhile (a compilation, a DeleteCache)
  private static Optional<Map.Entry<Path,String>> present(Path file){
    try{ return Optional.of(Map.entry(file, Files.readString(file))); }
    catch (NoSuchFileException e){ return Optional.empty(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static boolean changed(Path folder, long time){
    var res= new boolean[]{false};
    var visitor= new SimpleFileVisitor<Path>(){
      private FileVisitResult seen(BasicFileAttributes a){
        res[0] = a.lastModifiedTime().toMillis() > time;
        return res[0] ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
      }
      private boolean hidden(Path p){ return !p.equals(folder) && p.getFileName().toString().startsWith("."); }
      @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a){ return hidden(dir) ? FileVisitResult.SKIP_SUBTREE : seen(a); }
      @Override public FileVisitResult visitFile(Path file, BasicFileAttributes a){ return hidden(file) ? FileVisitResult.CONTINUE : seen(a); }
      @Override public FileVisitResult visitFileFailed(Path file, IOException e){ return FileVisitResult.CONTINUE; }
    };
    try{ Files.walkFileTree(folder, visitor); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return res[0];
  }
  private static Optional<Long> stamp(Path file){
    try{ return Optional.of(Files.getLastModifiedTime(file).toMillis()); }
    catch (NoSuchFileException e){ return Optional.empty(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  //As manager.TaggedText: the bytes of a name on Linux and macOS are the ones its file URI escapes.
  static String pathArg(Path path){
    var text= path.toString();
    if (!Info.windows){ return "Base16:"+HexFormat.of().withUpperCase().formatHex(uriBytes(path.toAbsolutePath().toUri().getRawPath())); }
    var bytes= new byte[text.length()*2];
    for (int i= 0; i < text.length(); i += 1){ bytes[2*i] = (byte)text.charAt(i); bytes[2*i+1] = (byte)(text.charAt(i) >> 8); }
    return "Base16:"+HexFormat.of().withUpperCase().formatHex(bytes);
  }
  private static byte[] uriBytes(String raw){
    var res= new ByteArrayOutputStream();
    for (int i= 0; i < raw.length(); i += 1){
      if (raw.charAt(i) != '%'){ res.write(raw.charAt(i)); continue; }
      res.write(HexFormat.fromHexDigits(raw, i+1, i+3));
      i += 2;
    }
    var bytes= res.toByteArray();
    return bytes.length > 1 && bytes[bytes.length-1] == '/' ? Arrays.copyOf(bytes, bytes.length-1) : bytes;
  }
  static String read(Path file){
    try{ return Files.readString(file); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static Path path(Object text){ return Info.taggedPath(text); }
  /// a run of fearlessMessage whose answer goes on: it ends with Eclipse at the latest
  static Process start(String message){
    try{
      var res= new ProcessBuilder(fearlessMessage.toString(), message).start();
      Runtime.getRuntime().addShutdownHook(new Thread(res::destroy));
      return res;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static Answer ask(String message){
    try{
      var process= new ProcessBuilder(fearlessMessage.toString(), message).start();
      var answers= new Answers(process.getInputStream());
      var first= answers.next();
      if (first == null){ return new Answer(false, "The Fearless manager gave no answer to "+message+"\n"+new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8)); }
      return new Answer(first.is("Applied"), answers.rest());
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static String applied(String message){
    var res= ask(message);
    if (!res.applied()){ throw new IllegalStateException(res.text()); }
    return res.text();
  }
  /// Sends the messages in order, up to the first one that the manager refuses: the reason is shown.
  static void send(String... messages){ sends.execute(() -> accepted(messages)); }
  static boolean accepted(String... messages){ return Stream.of(messages).map(ManagerLink::ask).allMatch(ManagerLink::shown); }
  private static boolean shown(Answer a){
    if (!a.applied()){ show(a.text()); }
    return a.applied();
  }
  static void show(String error){ StatusManager.getManager().handle(Status.error(error), StatusManager.SHOW|StatusManager.LOG); }
}
