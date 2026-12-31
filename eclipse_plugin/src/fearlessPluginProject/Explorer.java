package fearlessPluginProject;

import java.util.stream.Stream;

import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.navigator.CommonNavigator;

/// The Fearless explorer: the line above the projects says when Eclipse is not connected to the manager.
public final class Explorer extends CommonNavigator{
  static void refresh(){
    Display.getDefault().asyncExec(() -> Stream.of(PlatformUI.getWorkbench().getWorkbenchWindows()).flatMap(w -> Stream.of(w.getPages()))
      .map(p -> p.findView(FearlessPerspective.explorer)).filter(v -> v instanceof Explorer).forEach(v -> ((Explorer)v).updateTitle()));
  }
  @Override public void updateTitle(){
    super.updateTitle();
    setContentDescription(FearlessWatcher.connected() ? "" : "Not connected: open this perspective again.");
  }
}
