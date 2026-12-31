package fearlessPluginProject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jdt.junit.JUnitCore;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.statushandlers.StatusManager;
import org.osgi.framework.FrameworkUtil;


/// Connects to the manager each time the Fearless perspective opens, and mirrors the registered projects of the
/// manager into the workspace each time the manager tells a change. Every two seconds, reflects the files of
/// the mirrored projects: the error of the last compile into the
/// Problems view, and the unit test log the running main writes into the JUnit view.
/// A mirrored project lives in the workspace's own folder and reaches the real project folder
/// only through a linked folder, so Eclipse never writes into that folder. The linked folder
/// is refreshed every tick: the workspace learns of edits made on disk by anything but Eclipse
/// only through a refresh.
/// Mirrored projects carry the Fearless nature: only those are ever deleted (from the
/// workspace, never from disk) once the manager forgets them. A workspace project named like a registered
/// project that is not its mirror is an error shown once; any other error stops the job and is shown.
public final class FearlessWatcher extends Job implements IStartup{
  static final String srcName= "src";
  static final String mirrorPrefix= "fearless_";
  static IProject mirror(String alias){ return ResourcesPlugin.getWorkspace().getRoot().getProject(mirrorPrefix+alias); }
  /// where a new file or folder goes when r is selected: a mirrored project stands for the folder of its Fearless project
  static IResource place(IResource r){ return r instanceof IProject p && Nature.marks(p) ? p.getFolder(srcName) : r; }
  static String alias(IProject p){ return p.getName().startsWith(mirrorPrefix) ? p.getName().substring(mirrorPrefix.length()) : ""; }
  private static final String problemType= "fearlessPluginProject.problem";
  private static final Pattern at= Pattern.compile("(?m)^In file: fear:/(\\S+)\\n(?:.*\\n)*?(\\d+)\\| .*\\n *\\| [ ^~-]*\\^");
  private static final Pattern named= Pattern.compile("fear:/([^\\s\"]+)");
  private static volatile boolean stopped;
  private static volatile boolean connected;
  private static volatile Map<String,ManagerLink.Project> told= Map.of();
  private static volatile Map<String,ManagerLink.Project> projects= Map.of();
  private static FearlessWatcher watcher;
  private final Map<String,String> reports= new HashMap<>();
  private final Map<String,String> marks= new HashMap<>();
  private String error= "";
  private Map<String,ManagerLink.Project> seen= Map.of();
  /// the projects the manager told last
  static Map<String,ManagerLink.Project> projects(){ return projects; }
  /// the projects a Message can be about: none while Eclipse is not connected, since a Message would start the manager
  static Map<String,ManagerLink.Project> live(){ return connected ? projects : Map.of(); }
  static boolean connected(){ return connected; }
  public FearlessWatcher(){
    super("Fearless connect");
    setSystem(true);
    setRule(ResourcesPlugin.getWorkspace().getRoot());
  }
  @Override public void earlyStartup(){ watcher = this; FearlessPerspective.watch(); }
  static void opened(){ ManagerLink.sends.execute(FearlessWatcher::connect); }
  private static void connect(){
    if (!connected){
      var changes= new Answers(ManagerLink.start("Changes").getInputStream());
      if (changes.next() == null){ ManagerLink.show("The Fearless manager can not be reached: Eclipse is not connected."); return; }
      connected = true;
      Thread.startVirtualThread(() -> follow(changes));
    }
    refresh();
  }
  private static void follow(Answers changes){
    while (changes.next() != null){ ManagerLink.sends.execute(FearlessWatcher::refresh); }
    connected = false;
    Explorer.refresh();
    MainButton.refresh();
  }
  private static void refresh(){
    told = ManagerLink.projects();
    watcher.wakeUp();
    watcher.schedule();
    Explorer.refresh();
  }
  @Override protected IStatus run(IProgressMonitor monitor){
    if (stopped){ return Status.CANCEL_STATUS; }
    try{ tick(monitor); }
    catch (CoreException|RuntimeException|ExceptionInInitializerError e){
      stopped = true;
      StatusManager.getManager().handle(Status.error("Fearless stopped following the manager.", e), StatusManager.SHOW|StatusManager.LOG);
      return Status.CANCEL_STATUS;
    }
    if (!monitor.isCanceled()){ schedule(told == seen ? 2000 : 0); }
    return Status.OK_STATUS;
  }
  private void tick(IProgressMonitor monitor) throws CoreException{
    var next= told;
    var fresh= next != seen;
    seen = next;
    var root= ResourcesPlugin.getWorkspace().getRoot();
    if (fresh){
      var problem= problem(root, next);
      if (!problem.equals(error) && !problem.isEmpty()){ ManagerLink.show(problem); }
      error = problem;
      if (problem.isEmpty()){ mirror(root, next, monitor); }
    }
    for (var e : projects.entrySet()){
      var project= mirror(e.getKey());
      if (!project.isOpen()){ continue; }
      project.getFolder(srcName).refreshLocal(IResource.DEPTH_INFINITE, monitor);
      reflect(project, e.getValue());
    }
    MainButton.lookSoon();
  }
  private static String problem(IWorkspaceRoot root, Map<String,ManagerLink.Project> next){
    var touching= next.values().stream().map(ManagerLink.Project::folder).flatMap(f -> touching(f).stream()).findFirst();
    if (touching.isPresent()){ return touching.get()+"\nUntil that project or the workspace is somewhere else, the list of the Fearless projects does not change."; }
    var other= next.keySet().stream().map(FearlessWatcher::mirror).filter(p -> p.exists() && !Nature.marks(p)).findFirst();
    return other.map(p -> "The workspace has a project named \""+p.getName()+"\" that is not the mirror of the Fearless project \""+alias(p)+"\": rename it or delete it.").orElse("");
  }
  private void mirror(IWorkspaceRoot root, Map<String,ManagerLink.Project> next, IProgressMonitor monitor) throws CoreException{
    for (var p : root.getProjects()){
      if (Nature.marks(p) && !next.containsKey(alias(p))){ p.delete(false, true, monitor); }
    }
    marks.keySet().retainAll(next.keySet());
    for (var e : next.entrySet()){ mirror(mirror(e.getKey()), e.getValue(), monitor); }
    projects = next;
  }
  private void mirror(IProject project, ManagerLink.Project p, IProgressMonitor monitor) throws CoreException{
    if (!project.exists()){
      marks.remove(alias(project));
      project.create(monitor);
      project.open(monitor);
      var description= project.getDescription();
      description.setNatureIds(new String[]{Nature.id});
      project.setDescription(description, monitor);
    }
    project.open(monitor);
    var src= project.getFolder(srcName);
    //TO DECIDE AND TEST: a Windows folder whose name holds an unpaired surrogate is linked by its
    //exact path, but Eclipse saves the link in .project as UTF-8, where that unit becomes '?':
    //after Eclipse restarts, the mirror names a folder that does not exist.
    var location= new Path(p.folder().toString());
    if (!location.equals(src.getLocation())){ src.createLink(location, IResource.REPLACE|IResource.ALLOW_MISSING_LOCAL, monitor); }
  }
  static Optional<String> touching(java.nio.file.Path folder){
    var workspace= real(ResourcesPlugin.getWorkspace().getRoot().getLocation().toFile().toPath());
    if (!touchesMirrors(workspace, folder)){ return Optional.empty(); }
    return Optional.of("The folder \""+folder+"\" holds the Eclipse workspace \""+workspace+"\", or is in a folder of that workspace with a name that starts with \""+mirrorPrefix+"\": Eclipse can not list a Fearless project there.");
  }
  static boolean touchesMirrors(java.nio.file.Path workspace, java.nio.file.Path folder){
    return workspace.startsWith(folder) || (folder.startsWith(workspace) && folder.getName(workspace.getNameCount()).toString().startsWith(mirrorPrefix));
  }
  private static java.nio.file.Path real(java.nio.file.Path p){
    try{ return p.toRealPath(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private void reflect(IProject project, ManagerLink.Project p) throws CoreException{
    var alias= alias(project);
    var problem= ManagerLink.error(p.folder()).orElse("");
    var m= at.matcher(problem);
    var lined= m.find();
    var f= lined ? m : named.matcher(problem);
    var found= lined || f.find();
    var on= found ? project.getFolder(srcName).getFile(new Path(f.group(1))) : project;
    var target= found && on.exists() ? on : project;
    var key= problem+" on "+target.getFullPath();
    if (!key.equals(marks.put(alias, key))){
      project.deleteMarkers(problemType, true, IResource.DEPTH_INFINITE);
      mark(target, problem, lined && target != project ? Integer.parseInt(m.group(2)) : 0);
    }
    var report= UnitTests.report(alias, p.folder(), Follow.lastRun(alias));
    if (report.isEmpty() || report.get().equals(reports.put(alias, report.get()))){ return; }
    var copy= Platform.getStateLocation(FrameworkUtil.getBundle(getClass())).append("report.xml").toFile().toPath();
    try{ Files.writeString(copy, report.get()); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    JUnitCore.importTestRunSession(copy.toFile());
  }
  private static void mark(IResource on, String problem, int line) throws CoreException{
    if (problem.isEmpty()){ return; }
    var marker= on.createMarker(problemType);
    if (line > 0){ marker.setAttribute(IMarker.LINE_NUMBER, line); }
    marker.setAttribute(IMarker.MESSAGE, problem);
    marker.setAttribute(IMarker.SEVERITY, IMarker.SEVERITY_ERROR);
  }
}
