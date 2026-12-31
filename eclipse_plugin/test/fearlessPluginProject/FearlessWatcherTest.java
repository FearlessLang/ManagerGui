package fearlessPluginProject;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class FearlessWatcherTest{
  static final Path workspace= Path.of("a").resolve("ws").toAbsolutePath();
  static void touches(boolean expected, Path folder){ assertEquals(expected, FearlessWatcher.touchesMirrors(workspace, folder)); }
  @Test void aProjectCanBeInTheWorkspaceButNotWhereTheMirrorsAre(){
    touches(false, workspace.resolve("hello"));
    touches(false, workspace.resolve("group").resolve("fearless_hello"));
    touches(true, workspace.resolve("fearless_hello"));
    touches(true, workspace.resolve("fearless_hello").resolve("hello"));
  }
  @Test void aProjectCanNotHoldTheWorkspace(){
    touches(true, workspace);
    touches(true, workspace.getParent());
    touches(false, workspace.resolveSibling("ws2"));
  }
}
