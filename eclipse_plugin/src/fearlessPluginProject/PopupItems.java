package fearlessPluginProject;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;

/// The Fearless submenu of the right-click menu on a mirrored project or anything in it,
/// holding what Eclipse has no place of its own for: the kind switches the manager offers, the
/// window of the manager, and forgetting the project. Every entry
/// is one message to the manager.
public final class PopupItems extends CompoundContributionItem{
  @Override protected IContributionItem[] getContributionItems(){
    var selection= (IStructuredSelection)PlatformUI.getWorkbench().getActiveWorkbenchWindow().getSelectionService().getSelection();
    var alias= FearlessWatcher.alias(Adapters.adapt(selection.getFirstElement(), IResource.class).getProject());
    var p= FearlessWatcher.live().get(alias);
    var res= new ArrayList<IContributionItem>();
    if (p == null){ return new IContributionItem[0]; }
    var kinds= List.of(List.of("Back to idle", "idle"), List.of("Become data", "data"), List.of("Become code", "code"));
    kinds.stream().filter(k -> !k.get(1).equals(p.kind())).forEach(k -> res.add(action(k.get(0), () -> ManagerLink.send("Kind Name("+alias+") "+k.get(1)))));
    res.add(new Separator());
    res.add(action("Open the manager", () -> ManagerLink.send("Run Name(manager_gui) manager_gui.ManagerGui NoFile")));
    res.add(action("Forget project", () -> ManagerLink.send("Forget Name("+alias+")")));
    return res.toArray(IContributionItem[]::new);
  }
  private static IContributionItem action(String text, Runnable run){
    return new ActionContributionItem(new Action(text){ @Override public void run(){ run.run(); } });
  }
}
