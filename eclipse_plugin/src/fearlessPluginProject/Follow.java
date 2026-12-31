package fearlessPluginProject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

final class Follow{
  private static volatile Optional<Follow> followed= Optional.empty();
  private static final Map<String,Instant> runs= new ConcurrentHashMap<>();
  final String alias;
  final boolean compile;
  private Follow(String alias, boolean compile){ this.alias= alias; this.compile= compile; }
  static Optional<Follow> followed(){ return followed; }
  static void compile(String alias){ follow(alias, true, false, "Compile Name("+alias+")"); }
  static void terminateAndCompile(String alias){ follow(alias, true, true, "Compile Name("+alias+")"); }
  static Optional<Instant> lastRun(String alias){ return Optional.ofNullable(runs.get(alias)); }
  static void run(String alias, String main){
    runs.put(alias, Instant.now());
    follow(alias, false, false, "Run Name("+alias+") "+main+" NoFile");
  }
  private static void follow(String alias, boolean compile, boolean terminate, String message){
    var job= new Follow(alias, compile);
    followed = Optional.of(job);
    MainButton.refresh();
    ManagerLink.sends.execute(() -> job.start(terminate, message));
  }
  private void start(boolean terminate, String message){
    if (terminate){ ManagerLink.ask("Terminate Name("+alias+")"); }
    var process= ManagerLink.start("Follow Name("+alias+")");
    var answers= new Answers(process.getInputStream());
    answers.next();
    if (ManagerLink.accepted(message)){ Thread.startVirtualThread(() -> follow(process, answers)); return; }
    process.destroy();
    ended();
  }
  private void follow(Process process, Answers answers){
    try (var out= Output.start(alias)){
      for (var t= answers.next(); t != null && !t.is("Terminated") && followed.orElse(null) == this; t = answers.next()){
        if (!t.word()){ out.write(t.bytes()); }
      }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
    finally{ process.destroy(); ended(); }
  }
  private void ended(){
    followed = followed.filter(j -> j != this);
    MainButton.lookSoon();
    MainButton.refresh();
  }
}
