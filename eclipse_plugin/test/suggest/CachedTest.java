package suggest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.Fs;

final class CachedTest{
  /// the package lib of rank core, and the package app of rank app, with a map directive of app overriding the one of lib
  static Path project(Path dir){
    var res= dir.resolve("p");
    Fs.writeUtf8(res.resolve("p.fearless"), "");
    Fs.writeUtf8(res.resolve("_lib").resolve("_rank_core.fear"), "map y as _base in _app;\n");
    Fs.writeUtf8(res.resolve("_app").resolve("_rank_app.fear"), "use base.Main as Main;\nmap y as _lib in _app instead of _base;\n");
    Fs.writeUtf8(res.resolve("_app").resolve("a.fear"), "");
    return res;
  }
  static void nothing(Path project){
    assertEquals(Map.of(), Cached.packages(project, "app"));
    assertEquals("", Cached.rankText(project, "app"));
  }
  @Test void aFearFileOutsideOfAPackageGivesNothing(@TempDir Path dir){
    var project= project(dir);
    Fs.writeUtf8(project.resolve("top.fear"), "");
    nothing(project);
  }
  @Test void twoRankFilesInAPackageGiveNothing(@TempDir Path dir){
    var project= project(dir);
    Fs.writeUtf8(project.resolve("_app").resolve("_rank_tool.fear"), "");
    nothing(project);
  }
  @Test void theRankFileOfAPackageInsideAZipIsFound(@TempDir Path dir){
    var project= project(dir);
    Fs.ofV(() -> {
      try (var zip= new ZipOutputStream(Files.newOutputStream(project.resolve("extra.zip")))){
        zip.putNextEntry(new ZipEntry("_zp/_rank_core.fear"));
        zip.write("use base.Str as Str;\n".getBytes());
      }
    });
    assertEquals("use base.Str as Str;\n", Cached.rankText(project, "zp"));
  }
  @Test void theRankFileOfAPackageIsFoundUnderAnyFolderOfThePackage(@TempDir Path dir){
    var project= dir.resolve("p");
    Fs.writeUtf8(project.resolve("p.fearless"), "");
    Fs.writeUtf8(project.resolve("a").resolve("_app").resolve("sub").resolve("_rank_app.fear"), "use base.Str as Str;\n");
    Fs.writeUtf8(project.resolve("b").resolve("_app").resolve("x.fear"), "");
    assertEquals("use base.Str as Str;\n", Cached.rankText(project, "app"));
    assertEquals("", Cached.rankText(project, "lib"));
  }
  @Test void theMapDirectivesOfAPackageAreThoseOfTheRankFileOfHighestRank(@TempDir Path dir){
    var project= project(dir);
    assertEquals(Map.of("y", "lib"), Cached.packages(project, "app"));
    assertEquals(Map.of(), Cached.packages(project, "lib"));
  }
}
