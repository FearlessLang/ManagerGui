package fearlessPluginProject;

import java.util.List;

import org.eclipse.core.resources.ICommand;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectNature;
import org.eclipse.core.runtime.CoreException;

/// The nature marking a mirrored project: what the explorer filters, the launch shortcut
/// and the Fearless popup look for. Configuring it installs Builder.
public final class Nature implements IProjectNature{
  public static final String id= "fearlessPluginProject.nature";
  private IProject project;
  @Override public void configure() throws CoreException{
    var description= project.getDescription();
    var command= description.newCommand();
    command.setBuilderName(Builder.id);
    description.setBuildSpec(new ICommand[]{command});
    project.setDescription(description, null);
  }
  @Override public void deconfigure(){}
  @Override public IProject getProject(){ return project; }
  @Override public void setProject(IProject project){ this.project = project; }
  /// Eclipse tells the nature only of an open project: the file .project tells the nature of a closed one.
  /// While another thread makes or deletes a project, that project can exist with no file .project: the event at the end of that change asks again.
  public static boolean marks(IProject project){
    if (!project.exists()){ return false; }
    try{ return project.isOpen() ? project.hasNature(id) : List.of(project.getWorkspace().loadProjectDescription(project.getLocation().append(".project")).getNatureIds()).contains(id); }
    catch (CoreException e){ return false; }
  }
}
