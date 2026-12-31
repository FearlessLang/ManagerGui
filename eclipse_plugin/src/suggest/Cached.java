package suggest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.ZipInputStream;

import suggest.Tokens.Item;
import suggest.Tokens.Kind;

/// The packages of a project, the map directives of their rank files and the text of those files, read with the tokens
/// of the compiler from the files of the project folder. An invalid project gives none of them.
public final class Cached{
  private static final class Invalid extends RuntimeException{ private static final long serialVersionUID= 1L; }
  private record Ref(List<String> segments, String text){
    String name(){ return segments.getLast(); }
  }
  private record Pkg(String name, int rank, List<Ref> files){}
  private static final List<String> ranks= List.of(
    "_rank_base", "_rank_core", "_rank_driver", "_rank_worker", "_rank_framework", "_rank_accumulator", "_rank_tool", "_rank_app");
  /// the packages the map directives of the project give the package names written in pkg; none for a project this class finds invalid
  public static Map<String,String> packages(Path folder, String pkg){
    try{ return maps(packages(folder)).getOrDefault(pkg, Map.of()); }
    catch (Invalid e){ return Map.of(); }
  }
  /// the text of the rank file of the package pkg, under any folder _pkg; empty for a project this class finds invalid
  public static String rankText(Path folder, String pkg){
    try{ return packages(folder).stream().filter(p -> p.name().equals(pkg)).flatMap(p -> p.files().stream()).filter(r -> r.name().startsWith("_rank_")).map(Ref::text).findFirst().orElse(""); }
    catch (Invalid e){ return ""; }
  }
  /// target package to written name to package: of each map directive, the one of the rank file of highest rank
  private static Map<String,Map<String,String>> maps(List<Pkg> pkgs){
    var res= new HashMap<String,Map<String,String>>();
    pkgs.stream().sorted(Comparator.comparingInt(Pkg::rank)).flatMap(Cached::directives).forEach(d -> res.computeIfAbsent(d.get(2), k -> new HashMap<>()).put(d.get(0), d.get(1)));
    return res;
  }
  /// [in, out, target] of each `map in as _out in _target` of the rank file of the package
  private static Stream<List<String>> directives(Pkg p){
    var text= p.files().stream().filter(r -> r.name().startsWith("_rank_")).findFirst().orElseThrow().text();
    var items= Tokens.group(Tokens.tokens(text)).items;
    return IntStream.range(0, items.size()-5).filter(j -> map(items, j))
      .mapToObj(j -> List.of(Tokens.text(items.get(j+1)), Tokens.text(items.get(j+3)).substring(1), Tokens.text(items.get(j+5)).substring(1)));
  }
  private static boolean map(List<Item> items, int j){
    return word(items.get(j), "map") && Tokens.is(items.get(j+1), Kind.LowercaseId) && word(items.get(j+2), "as") && folder(items.get(j+3)) && word(items.get(j+4), "in") && folder(items.get(j+5));
  }
  private static boolean word(Item it, String w){ return Tokens.is(it, Kind.LowercaseId) && Tokens.text(it).equals(w); }
  private static boolean folder(Item it){ return Tokens.is(it, Kind.LowercaseId) && Tokens.text(it).startsWith("_"); }
  private static List<Pkg> packages(Path folder){
    var byPkg= new LinkedHashMap<String,List<Ref>>();
    for (var r : refs(folder)){
      var pkg= pkg(r);
      if (pkg.isEmpty() && r.name().endsWith(".fear")){ throw new Invalid(); }
      pkg.ifPresent(n -> byPkg.computeIfAbsent(n, k -> new ArrayList<>()).add(r));
    }
    return byPkg.entrySet().stream().map(e -> new Pkg(e.getKey(), rank(e.getValue()), e.getValue())).toList();
  }
  private static Optional<String> pkg(Ref r){
    var candidates= r.segments().stream().filter(s -> s.startsWith("_") && !s.contains(".")).toList();
    if (candidates.size() > 1){ throw new Invalid(); }
    return candidates.stream().findAny().map(s -> s.substring(1));
  }
  private static int rank(List<Ref> files){
    var reserved= files.stream().filter(r -> r.name().startsWith("_rank_")).toList();
    if (reserved.size() != 1){ throw new Invalid(); }
    var name= reserved.getFirst().name();
    if (!name.endsWith(".fear")){ throw new Invalid(); }
    var stem= name.substring(0, name.indexOf('.'));
    for (int i= 0; i < ranks.size(); i += 1){
      var pref= ranks.get(i);
      if (stem.equals(pref)){ return (i+1)*1000+999; }
      if (!stem.startsWith(pref)){ continue; }
      var digits= stem.substring(pref.length());
      if (!digits.matches("[0-9]{3}")){ throw new Invalid(); }
      return (i+1)*1000+Integer.parseInt(digits);
    }
    throw new Invalid();
  }
  private static List<Ref> refs(Path folder){
    var res= new ArrayList<Ref>();
    try (var all= Files.walk(folder)){
      for (var p : all.filter(p -> !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).toList()){
        var segments= StreamSupport.stream(folder.relativize(p).spliterator(), false).map(Path::toString).toList();
        if (invisible(segments)){ continue; }
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)){ throw new Invalid(); }
        if (!segments.getLast().endsWith(".zip")){ res.add(new Ref(segments, segments.getLast().startsWith("_rank_") ? Files.readString(p) : "")); continue; }
        try (var in= Files.newInputStream(p)){ zip(unzipped(segments), in, res); }
      }
    }
    catch (IOException|UncheckedIOException e){ throw new Invalid(); }
    res.removeIf(r -> invisible(r.segments()));
    return res;
  }
  private static void zip(List<String> at, InputStream in, ArrayList<Ref> res) throws IOException{
    var zip= new ZipInputStream(in, StandardCharsets.UTF_8);
    for (var e= zip.getNextEntry(); e != null; e = zip.getNextEntry()){
      if (e.isDirectory()){ continue; }
      var segments= Stream.concat(at.stream(), Stream.of(e.getName().split("/"))).toList();
      if (e.getName().endsWith(".zip")){ zip(unzipped(segments), new ByteArrayInputStream(zip.readAllBytes()), res); continue; }
      res.add(new Ref(segments, segments.getLast().startsWith("_rank_") ? new String(zip.readAllBytes(), StandardCharsets.UTF_8) : ""));
    }
  }
  private static List<String> unzipped(List<String> segments){
    var last= segments.getLast();
    return Stream.concat(segments.stream().limit(segments.size()-1), Stream.of(last.substring(0, last.length()-4))).toList();
  }
  private static boolean invisible(List<String> segments){ return segments.stream().anyMatch(s -> s.startsWith(".")); }
}
