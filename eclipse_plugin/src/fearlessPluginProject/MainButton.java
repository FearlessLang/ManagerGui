package fearlessPluginProject;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.expressions.IEvaluationContext;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.e4.ui.workbench.UIEvents;
import org.eclipse.jface.resource.ResourceLocator;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.LabelProvider;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.ISources;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.commands.IElementUpdater;
import org.eclipse.ui.dialogs.ListDialog;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.menus.UIElement;

public final class MainButton extends AbstractHandler implements IElementUpdater{
  static final String id= "fearlessPluginProject.main";
  enum Action{ none, compile, run }
  record State(Action action, List<String> mains){}
  private static volatile Map<String,State> found= Map.of();
  private static final Map<IWorkbenchWindow,String> targets= new ConcurrentHashMap<>();
  private static final Map<String,String> lastMain= new ConcurrentHashMap<>();
  private final Set<IWorkbenchWindow> watched= new HashSet<>();
  static void lookSoon(){ ManagerLink.sends.execute(MainButton::look); }
  private static void look(){
    var live= FearlessWatcher.live();
    var next= targets.values().stream().distinct().filter(live::containsKey).collect(Collectors.toMap(a -> a, a -> of(a, live.get(a))));
    if (next.equals(found)){ return; }
    found = Map.copyOf(next);
    refresh();
  }
  static void refresh(){
    Display.getDefault().asyncExec(() -> {
      var workbench= PlatformUI.getWorkbench();
      workbench.getService(ICommandService.class).refreshElements(id, null);
      workbench.getService(IEventBroker.class).post(UIEvents.REQUEST_ENABLEMENT_UPDATE_TOPIC, UIEvents.ALL_ELEMENT_ID);
    });
  }
  private static State of(String alias, ManagerLink.Project p){
    if (p.kind().equals("idle")){ return new State(Action.none, List.of()); }
    if (!ManagerLink.upToDate(alias)){ return new State(Action.compile, List.of()); }
    return p.kind().equals("code") ? new State(Action.run, ManagerLink.mains(p.folder())) : new State(Action.none, List.of());
  }
  @Override public Object execute(ExecutionEvent event){
    var alias= target(HandlerUtil.getActiveWorkbenchWindow(event)).orElseThrow();
    if (runs(alias)){ ManagerLink.send("Terminate Name("+alias+")"); return null; }
    var s= found.get(alias);
    if (s.action() == Action.compile){ Follow.compile(alias); return null; }
    (s.mains().size() == 1 ? Optional.of(s.mains().getFirst()) : chosen(alias, s, HandlerUtil.getActiveShell(event))).ifPresent(m -> Follow.run(alias, m));
    return null;
  }
  private static boolean runs(String alias){ return Follow.followed().filter(f -> !f.compile && f.alias.equals(alias)).isPresent(); }
  /// The main selected in the dialog; none when the dialog is cancelled.
  private static Optional<String> chosen(String alias, State s, Shell shell){
    var dialog= new ListDialog(shell);
    dialog.setContentProvider(ArrayContentProvider.getInstance());
    dialog.setLabelProvider(new LabelProvider());
    dialog.setTitle("Fearless");
    dialog.setMessage("Main to run:");
    dialog.setInput(s.mains());
    dialog.setInitialSelections(lastMain.getOrDefault(alias, s.mains().getFirst()));
    if (dialog.open() != Window.OK){ return Optional.empty(); }
    var res= Stream.of(dialog.getResult()).map(m -> (String)m).findFirst();
    res.ifPresent(m -> lastMain.put(alias, m));
    return res;
  }
  @Override public void setEnabled(Object context){
    var window= ((IEvaluationContext)context).getVariable(ISources.ACTIVE_WORKBENCH_WINDOW_NAME);
    setBaseEnabled(window instanceof IWorkbenchWindow w && target(w).filter(MainButton::pressable).isPresent());
  }
  private static boolean pressable(String alias){
    if (Follow.followed().isPresent()){ return runs(alias); }
    var s= found.get(alias);
    return s != null && (s.action() == Action.compile || !s.mains().isEmpty());
  }
  @Override public void updateElement(UIElement element, @SuppressWarnings("rawtypes") Map parameters){
    var window= element.getServiceLocator().getService(IWorkbenchWindow.class);
    if (watched.add(window)){ window.getSelectionService().addPostSelectionListener((part, selection) -> refresh()); }
    var alias= target(window);
    if (alias.isPresent() && !alias.get().equals(targets.put(window, alias.get()))){ lookSoon(); }
    var terminate= alias.filter(MainButton::runs).isPresent();
    var s= alias.map(found::get).orElse(new State(Action.none, List.of()));
    var icon= terminate ? List.of("org.eclipse.debug.ui", "icons/full/elcl16/terminate_co.png") : switch (s.action()){
      case compile -> List.of("org.eclipse.ui.ide", "icons/full/etool16/build_exec.png");
      case run, none -> List.of("org.eclipse.debug.ui", s.mains().size() > 1 ? "icons/full/etool16/run_exc.png" : "icons/full/obj16/lrun_obj.png");
    };
    element.setIcon(ResourceLocator.imageDescriptorFromBundle(icon.get(0), icon.get(1)).orElseThrow());
    var verb= terminate ? "Terminate" : switch (s.action()){ case compile -> "Compile"; case run, none -> s.mains().size() > 1 ? "Run V" : "Run"; };
    element.setTooltip(alias.map(a -> verb+" "+a).orElse(verb));
  }
  private static Optional<String> target(IWorkbenchWindow window){
    var page= Optional.ofNullable(window.getActivePage());
    var selected= page.filter(p -> !(p.getActivePart() instanceof IEditorPart)).map(p -> p.getSelection()).filter(s -> s instanceof IStructuredSelection).map(s -> ((IStructuredSelection)s).getFirstElement());
    var edited= page.map(p -> p.getActiveEditor()).map(e -> (Object)e.getEditorInput());
    return Stream.of(selected, edited).flatMap(Optional::stream).map(o -> Adapters.adapt(o, IResource.class)).filter(r -> r != null)
      .map(r -> FearlessWatcher.alias(r.getProject())).filter(FearlessWatcher.live()::containsKey).findFirst();
  }
}
