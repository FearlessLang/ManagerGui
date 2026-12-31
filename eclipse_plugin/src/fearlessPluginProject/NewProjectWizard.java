package fearlessPluginProject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.INewWizard;
import org.eclipse.ui.IWorkbench;

/// File > New > Fearless Project: a folder, made if missing, or a zip file, registered with the
/// manager by a Register message. An empty folder first gets the .fearless file that makes it
/// a project named like that folder, and the demo, whose project becomes code by a Kind message.
public final class NewProjectWizard extends Wizard implements INewWizard{
  private final Page page= new Page();
  @Override public void init(IWorkbench workbench, IStructuredSelection selection){ setWindowTitle("New Fearless Project"); }
  @Override public void addPages(){ addPage(page); }
  @Override public boolean performFinish(){
    var name= page.at().getFileName().toString();
    try{
      var at= (Files.isRegularFile(page.at()) ? page.at() : Files.createDirectories(page.at())).toRealPath();
      var register= "Register "+ManagerLink.pathArg(at);
      if (Files.isDirectory(at) && empty(at)){ Files.writeString(at.resolve(name+".fearless"), "\n"); }
      if (page.demo.isEmpty()){ ManagerLink.send(register); return true; }
      write(at, page.demo);
      ManagerLink.send(register, "Kind Name("+name+") code");
      return true;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static boolean empty(Path folder) throws IOException{
    try (var s= Files.list(folder)){ return s.allMatch(f -> f.getFileName().toString().startsWith(".")); }
  }
  private static final List<String> demos= List.of("", "Hello world", "Simple GUI", "Shortcut and OpenWith");
  private static void write(Path folder, String demo) throws IOException{
    switch (demo){
      case "Hello world" -> Files.writeString(Files.createDirectories(folder.resolve("_hello")).resolve("_rank_app.fear"), hello);
      case "Simple GUI" -> Files.writeString(Files.createDirectories(folder.resolve("_gui")).resolve("_rank_app.fear"), gui);
      default -> {
        var icons= Files.createDirectories(folder.resolve("_open").resolve("icons"));
        Files.writeString(folder.resolve("_open").resolve("_rank_app.fear"), open);
        png(icons.resolve("app.png"), true);
        png(icons.resolve("file.png"), false);
      }
    }
  }
  private static void png(Path file, boolean app){
    var data= new ImageData(64, 64, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
    for (int y= 0; y < 64; y += 1){ for (int x= 0; x < 64; x += 1){ data.setPixel(x, y, app ? appPixel(x, y) : filePixel(x, y)); } }
    var loader= new ImageLoader();
    loader.data = new ImageData[]{data};
    loader.save(file.toString(), SWT.IMAGE_PNG);
  }
  private static int appPixel(int x, int y){ return x >= 22 && x <= 46 && Math.abs(y-32) <= (46-x)/2 ? 0xFFFFFF : 0x2F6FD0; }
  private static int filePixel(int x, int y){
    var border= x < 3 || x > 60 || y < 3 || y > 60;
    var line= x > 10 && x < 54 && y > 12 && y < 54 && y % 8 == 0;
    return border ? 0xB08A00 : line ? 0x8A8A8A : 0xFFE680;
  }
  private static final String hello= """
use base.Main as Main;

Hello: Main { sys -> sys.out.println("Hello World!") }
""";
  private static final String gui= """
use base.Main as Main;
use base.Consumer as Consumer;
use base.Frame as Frame;
use base.Color as Color;
use base.Debug as Debug;

Window: Main { sys -> sys.gui.name "Hello Fearless" .run HelloFrame }
HelloFrame: Consumer[mut Frame]{::
  .content.pane{::
    .background (Color.ghostWhite)
    .label{:: .text "Hello from a Fearless window" }
    .button{::
      .text "Say hi"
      .background (Color.rubberDuck)
      .action{Debug#"Hi from the button"}
      }
    }
  }
""";
  private static final String open= """
use base.Main as Main;
use base.Shortcut as Shortcut;
use base.OpenWith as OpenWith;
use base.Consumer as Consumer;
use base.Frame as Frame;
use base.Color as Color;
use base.Block as Block;
use base.Void as Void;
use base.Pane as Pane;
use base.Slot as Slot;
use base.Slots as Slots;
use base.WidthNat as WidthNat;
use base.HeightNat as HeightNat;
use base.CapInputCursor as CapInputCursor;
use base.StrCleaners as StrCleaners;

ByShortcut: Main, Shortcut[IconsApp] { sys -> sys.gui.name "Shortcut" .run ShortcutFrame }
ByOpenWith: Main, OpenWith[IconsFile] { sys -> sys.gui.name "OpenWith" .run{f -> Block#
  .let[mut Slot[mut Pane]] lines= {Slots#[mut Pane]}
  .let[mut CapInputCursor] at= {sys.inputCursor}
  .return{f
    .icon(IconsFile.consumeImage("icon of the window"))
    .title "drop more files here"
    .virtualPixelSpace(WidthNat#600, HeightNat#400)
    .modelFps(10, {:: .action{ShowFiles#(at, lines!)}})
    .content.pane{::
      .background (Color.rubberDuck)
      .vertical .minPerLine 1000000 .heightGap 0
      .save lines
      }
    }
  }}
ShortcutFrame: Consumer[mut Frame]{::
  .content.pane{::
    .background (Color.ghostWhite)
    .label{:: .text "Started from the shortcut file by_shortcut.fapp... in the project folder." }
    }
  }
ShowFiles: {#(at: mut CapInputCursor, lines: mut Pane): Void -> at#.match{
  .empty -> Void;
  .some file -> Block#
    .do{(file.readStr(StrCleaners.softText)).split("" | "").flow.for{l -> Block#(lines.label{:: .text l .topInset 0 .bottomInset 0}, Void)}}
    .do{at.next}
    .return{this#(at, lines)}
  }}
""";
  private static final class Page extends WizardPage{
    private Text folder;
    private String demo= "";
    Page(){
      super("folder");
      setTitle("Fearless Project");
      setDescription("The folder or the zip file of a project. An empty folder becomes a new project with the name of that folder.");
    }
    Path at(){ return Path.of(folder.getText().strip()).toAbsolutePath().normalize(); }
    @Override public void createControl(Composite parent){
      var root= new Composite(parent, SWT.NONE);
      root.setLayout(new GridLayout(4, false));
      new Label(root, SWT.NONE).setText("Folder:");
      folder = new Text(root, SWT.BORDER);
      folder.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
      folder.addModifyListener(e -> validate());
      browse(root, "Folder...", () -> new DirectoryDialog(getShell()).open());
      browse(root, "Zip file...", this::zip);
      var label= new Label(root, SWT.NONE);
      label.setText("Content:");
      label.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false, 1, demos.size()));
      demos.forEach(d -> radio(root, d));
      setPageComplete(false);
      setControl(root);
    }
    private void radio(Composite root, String d){
      var b= new Button(root, SWT.RADIO);
      b.setText(d.isEmpty() ? "The folder or zip file as it is" : "Demo: "+d+" (the project becomes code)");
      b.setSelection(d.isEmpty());
      b.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 3, 1));
      b.addListener(SWT.Selection, e -> { if (b.getSelection()){ demo = d; validate(); } });
    }
    private void validate(){
      var problem= problem();
      setErrorMessage(problem.orElse(null));
      setPageComplete(problem.isEmpty());
    }
    private Optional<String> problem(){
      if (folder.getText().isBlank()){ return Optional.of("Choose the folder or the zip file of the project."); }
      var f= at();
      var workspace= ResourcesPlugin.getWorkspace().getRoot().getLocation().toFile().toPath();
      if (touch(f, workspace)){ return Optional.of("\""+f+"\" and the Eclipse workspace \""+workspace+"\" are inside one another: Eclipse lists no such project."); }
      var touched= FearlessWatcher.live().values().stream().map(ManagerLink.Project::folder).filter(p -> touch(f, p)).findFirst();
      try{
        var fresh= !Files.exists(f) || (Files.isDirectory(f) && empty(f));
        if (!demo.isEmpty() && !fresh){ return Optional.of("\""+f+"\" is not a new or empty folder: a demo goes in a new or empty folder."); }
        if (!fresh){ return Optional.empty(); }
      }
      catch (IOException e){ return Optional.of("The folder \""+f+"\" cannot be read: "+e.getMessage()); }
      if (touched.isPresent()){ return Optional.of("\""+f+"\" and \""+touched.get()+"\" are inside one another: a Fearless project is outside every other Fearless project."); }
      var name= f.getFileName().toString();
      return Names.project(name).or(() -> FearlessWatcher.live().containsKey(name) ? Optional.of("A Fearless project named \""+name+"\" is already there: a new project has the name of its folder.") : Optional.empty());
    }
    private static boolean touch(Path a, Path b){ return a.startsWith(b) || b.startsWith(a); }
    private void browse(Composite root, String text, Supplier<String> dialog){
      var b= new Button(root, SWT.PUSH);
      b.setText(text);
      b.addListener(SWT.Selection, e -> Optional.ofNullable(dialog.get()).ifPresent(folder::setText));
    }
    private String zip(){
      var dialog= new FileDialog(getShell());
      dialog.setFilterExtensions(new String[]{"*.zip"});
      return dialog.open();
    }
  }
}
