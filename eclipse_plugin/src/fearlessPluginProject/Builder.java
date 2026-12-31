package fearlessPluginProject;

import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.runtime.IProgressMonitor;

/// Project > Build asks the manager to compile a project that is not idle, following the compile; Project > Clean asks it to delete the compilation cache. An automatic
/// build asks nothing: saving a file compiles through Save. Eclipse turns the build of a project it never built,
/// and the build after a Clean, into a full build, which no user asked for: only an incremental build asks.
public final class Builder extends IncrementalProjectBuilder{
  public static final String id= "fearlessPluginProject.builder";
  @Override protected IProject[] build(int kind, Map<String,String> args, IProgressMonitor monitor){
    if (kind != INCREMENTAL_BUILD){ return null; }
    var alias= FearlessWatcher.alias(getProject());
    var p= FearlessWatcher.live().get(alias);
    if (p != null && !p.kind().equals("idle") && Follow.followed().isEmpty()){ Follow.compile(alias); }
    return null;
  }
  @Override protected void clean(IProgressMonitor monitor){
    var alias= FearlessWatcher.alias(getProject());
    if (FearlessWatcher.live().containsKey(alias)){ ManagerLink.send("DeleteCache Name("+alias+")"); }
  }
}
