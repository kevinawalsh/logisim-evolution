/**
 * This file is part of Logisim-evolution.
 *
 * Logisim-evolution is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Logisim-evolution is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * for more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with Logisim-evolution.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Original code by Carl Burch (http://www.cburch.com), 2011.
 * Subsequent modifications by:
 *   + Haute École Spécialisée Bernoise
 *     http://www.bfh.ch
 *   + Haute École du paysage, d'ingénierie et d'architecture de Genève
 *     http://hepia.hesge.ch/
 *   + Haute École d'Ingénierie et de Gestion du Canton de Vaud
 *     http://www.heig-vd.ch/
 *   + REDS Institute - HEIG-VD, Yverdon-les-Bains, Switzerland
 *     http://reds.heig-vd.ch
 * This version of the project is currently maintained by:
 *   + Kevin Walsh (kwalsh@holycross.edu, http://mathcs.holycross.edu/~kwalsh)
 */

package com.bfh.logisim.fpga;
import static com.bfh.logisim.fpga.Strings.S;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JOptionPane;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ButtonGroup;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileFilter;

import com.bfh.logisim.download.Toolchain;
import com.bfh.logisim.settings.BoardList;
import com.cburch.logisim.data.Bounds;
import com.cburch.logisim.file.Loader;
import com.cburch.logisim.gui.generic.ComboBox;
import com.cburch.logisim.gui.generic.LFrame;
import com.cburch.logisim.prefs.AppPreferences;
import com.cburch.logisim.util.Errors;
import com.cburch.logisim.util.JDialogOk;
import com.cburch.logisim.util.JFileChoosers;
import com.cburch.logisim.proj.Projects;
import com.cburch.logisim.util.LocaleListener;
import com.cburch.logisim.util.LocaleManager;
import com.cburch.logisim.util.WindowMenuItemManager;

public class BoardEditor extends LFrame.Dialog {

  private static class WinMenuManager extends WindowMenuItemManager implements LocaleListener {
    WinMenuManager() {
      super(S.get("FPGABoardEditor"), true);
      LocaleManager.addLocaleListener(this);
    }
    @Override
    public JFrame getJFrame(boolean create, java.awt.Component parent) {
      return create ? getInstance() : INSTANCE;
    }
    @Override
    public void localeChanged() {
      setText(S.get("FPGABoardEditor"));
    }
  }

  private static BoardEditor INSTANCE = null;
  private static WinMenuManager MENU_MANAGER = null;

  public static void initializeManager() {
    MENU_MANAGER = new WinMenuManager();
  }

  public static void open() {
    BoardEditor f = getInstance();
    f.setVisible(true);
    f.toFront();
  }

  private static BoardEditor getInstance() {
    if (INSTANCE == null)
      INSTANCE = new BoardEditor();
    return INSTANCE;
  }

  public static boolean confirmCloseForQuit() {
    return INSTANCE == null || INSTANCE.confirmClose();
  }

  public static boolean isOpenAndDirty() {
    return INSTANCE != null && INSTANCE.isVisible() && INSTANCE.dirty;
  }

  private static TreeMap<String, String> VENDORS = new TreeMap<>();
  static {
    VENDORS.put("Altera or Intel", "Altera");
    VENDORS.put("Gowin", "Gowin");
    VENDORS.put("Lattice Semiconductor", "Lattice");
    VENDORS.put("Xilinx or AMD", "Xilinx");
  }

  private static String vendorDisplayName(String internalName) {
    for (var entry : VENDORS.entrySet()) {
	    if (entry.getValue().equals(internalName)) {
	        return entry.getKey();
	    }
    }
    return internalName;
  }

  private static Color DEFAULT_BG = UIManager.getColor("TextField.background");
  private static Color ERROR_BG = Color.PINK;

  private JButton save;
  private JTextField name, codename;

  // FIXME: make Board mutable and just use a Board here, not a bunch of member variables
  private BoardPanel image;
  private Chipset fpga;
  public LinkedList<BoardIO> ioComponents = new LinkedList<>();
  public BoardIO selectedIO = null;
  private IOSidebarPanel sidebar;
  private String defaultSynthesisTool = null, defaultProgrammingTool = null;
  private ArrayList<String> toolchainNames = new ArrayList<>();
  private ArrayList<Integer> toolchainCapabilities = new ArrayList<>(); // 1=synthesis, 2=programming, 3=both
  private ArrayList<LinkedHashMap<String, String>> toolchainParams = new ArrayList<>(); // key - > val
  private boolean dirty = false;
  private File currentFile = null;

  private BoardEditor() {
    super(null);
    setTitle(S.get("FPGABoardEditor"));
    LFrame.attachIcon(this, "resources/logisim/img/fpga-icon-%d.png");
    if (getLogisimMenuBar() != null)
      getLogisimMenuBar().setSaveHandler(() -> doSave(), () -> doSaveAs());

    setResizable(false);
    setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    addWindowListener(new java.awt.event.WindowAdapter() {
      @Override public void windowClosing(java.awt.event.WindowEvent e) {
        if (BoardEditor.this.confirmClose()) BoardEditor.this.setVisible(false);
      }
    });
    setLayout(new BorderLayout());

    image = new BoardPanel(this);
    sidebar = new IOSidebarPanel();

    JPanel center = new JPanel(new BorderLayout());
    center.add(image, BorderLayout.CENTER);
    center.add(sidebar, BorderLayout.EAST);
    add(center, BorderLayout.CENTER);

    // --- "FPGA Board Settings" titled panel ---
    name = new PlaceholderTextField(20, () -> "(required) a unique friendly name or description");
    name.setEnabled(true);
    // name.setToolTipText("A unique, user-friendly name or description.");

    codename = new PlaceholderTextField(20, () -> {
      if (name.getText().trim().isEmpty()) return "(optional) used by some toolchains as board ID, if not otherwise specified";
      else return Board.generateCodename(name.getText(), "");
    });
    codename.setEnabled(true);
    codename.setToolTipText("A short identifier, used as a fallback if a toolchain-specific name is not specified.");
    name.getDocument().addDocumentListener(new DocumentListener() {
      public void insertUpdate(DocumentEvent e)  { codename.repaint(); BoardEditor.this.markDirty(); }
      public void removeUpdate(DocumentEvent e)  { codename.repaint(); BoardEditor.this.markDirty(); }
      public void changedUpdate(DocumentEvent e) { codename.repaint(); BoardEditor.this.markDirty(); }
    });

    JButton chipset = new JButton("Configure Chipset");
    chipset.addActionListener(e -> doChipsetDialog());

    JButton tools = new JButton("Configure Toolchains");
    tools.addActionListener(e -> doToolchainsDialog());

    JButton pic = new JButton("Change Picture");
    pic.addActionListener(e -> doChangeImage());

    JPanel settingsPanel = new JPanel(new GridBagLayout());
    settingsPanel.setBorder(BorderFactory.createCompoundBorder(
        BorderFactory.createEmptyBorder(15, 15, 15, 15),
        BorderFactory.createTitledBorder("FPGA Board Settings")));
    GridBagConstraints sc = new GridBagConstraints();
    sc.insets = new Insets(2, 4, 2, 4);
    sc.fill = GridBagConstraints.HORIZONTAL;
    sc.gridy = 0;
    sc.gridx = 0; sc.weightx = 0; settingsPanel.add(new JLabel("Board Name:"), sc);
    sc.gridx = 1; sc.weightx = 1; settingsPanel.add(name, sc);
    sc.gridx = 2; sc.weightx = 0; settingsPanel.add(chipset, sc);
    sc.gridx = 3; sc.weightx = 0; settingsPanel.add(tools, sc);
    sc.gridy = 1;
    sc.gridx = 0; sc.weightx = 0; settingsPanel.add(new JLabel("Code Name:"), sc);
    sc.gridx = 1; sc.weightx = 1; settingsPanel.add(codename, sc);
    sc.gridx = 2; sc.weightx = 0; settingsPanel.add(pic, sc);

    // --- Bottom action buttons row ---
    JPanel bottomButtons = new JPanel();

    JButton builtin = new JButton("Load Built-in FPGA Board");
    builtin.addActionListener(e -> doBuiltin());
    bottomButtons.add(builtin);

    JButton load = new JButton("Load Board from XML");
    load.addActionListener(e -> doLoad());
    bottomButtons.add(load);
    
    JButton reset = new JButton("Reset All");
    reset.addActionListener(e -> { clear(); });
    bottomButtons.add(reset);

    JButton cancel = new JButton("Close");
    cancel.addActionListener(e -> { if (confirmClose()) setVisible(false); });
    bottomButtons.add(cancel);

    save = new JButton("Save Board");
    save.addActionListener(e -> doSave());
    save.setEnabled(false);
    bottomButtons.add(save);

    JPanel south = new JPanel();
    south.setLayout(new BoxLayout(south, BoxLayout.PAGE_AXIS));
    south.add(settingsPanel);
    south.add(bottomButtons);
    add(south, BorderLayout.SOUTH);

    pack();
    setLocationRelativeTo(null);
  }

  // public void doModal(JDialog dlg, int x, int y) {
  //   dlg.pack();
  //   Point p = getLocationOnScreen();
  //   dlg.setLocation(p.x+x-dlg.getWidth()/2, p.y+y-10);
  //   dlg.setModal(true);
  //   dlg.setResizable(false);
  //   dlg.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
  //   dlg.setAlwaysOnTop(true);
  //   dlg.setVisible(true);
  // }

  private boolean saveToFile(File file) {
    String boardname = name.getText().trim();
    String id = codename.getText().trim();
    Board board = new Board(boardname, id, fpga, image.getOriginalImage(), image.getFormat(), image.getOriginalBytes());
    board.addComponents(ioComponents);
    if (defaultSynthesisTool != null)
      board.setDefaultSynthesisTool(defaultSynthesisTool);
    if (defaultProgrammingTool != null)
      board.setDefaultProgrammingTool(defaultProgrammingTool);
    for (int i = 0; i < toolchainNames.size(); i++) {
      String tc = toolchainNames.get(i);
      int caps = toolchainCapabilities.get(i);
      board.addToolchain(tc,
          caps == 1 ? "synthesis" :
          caps == 2 ? "programming" :
          caps == 3 ? "synthesis,programming" :
          "none");
      toolchainParams.get(i).forEach((k, v) -> board.setToolchainParam(tc, k, v));
    }
    if (!BoardWriter.write(file, board))
      return false;
    currentFile = file;
    dirty = false;
    Projects.projectCleaned();
    return true;
  }

  private boolean doSave() {
    String boardname = name.getText().trim();
    if (boardname.isEmpty()) {
      Errors.title("Error").warn("A board name must be specified before saving.");
      return false;
    }
    File file = currentFile;
    if (file != null) {
      if (saveToFile(file)) return true;
      // retained path failed; fall back to picker
    } else if (ioComponents.isEmpty()) {
      Errors.title("Warning").warn("No I/O resources have been specified.\n"
          + "Before saving, you may want to draw rectangles on the image\n"
          + "to specify I/O resources for this FPGA board.");
    }
    String id = codename.getText().trim();
    file = getSaveFile(boardname, id);
    if (file == null) return false;
    return saveToFile(file);
  }

  private boolean doSaveAs() {
    String boardname = name.getText().trim();
    if (boardname.isEmpty()) {
      Errors.title("Error").warn("A board name must be specified before saving.");
      return false;
    }
    if (ioComponents.isEmpty()) {
      Errors.title("Warning").warn("No I/O resources have been specified.\n"
          + "Before saving, you may want to draw rectangles on the image\n"
          + "to specify I/O resources for this FPGA board.");
    }
    String id = codename.getText().trim();
    File file = getSaveFile(boardname, id);
    if (file == null) return false;
    return saveToFile(file);
  }

  private void markDirty() {
    dirty = true;
    Projects.projectDirtied();
  }

  private boolean confirmClose() {
    if (!dirty)
      return true;
    toFront();
    boolean canSave = save.isEnabled();
    String[] options = canSave
        ? new String[] { S.get("boardEditorSaveOption"), S.get("boardEditorDiscardOption"), S.get("boardEditorCancelOption") }
        : new String[] { S.get("boardEditorDiscardOption"), S.get("boardEditorCancelOption") };
    int result = JOptionPane.showOptionDialog(this,
        S.get("boardEditorUnsavedMessage"),
        S.get("boardEditorUnsavedTitle"),
        0, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
    if (canSave && result == 0)
      return doSave();
    return result == (canSave ? 1 : 0);
  }

  private void doBuiltin() {
    ComboBox<String> boardsList = new ComboBox<>();
    BoardList.refresh();
    for (String boardname : BoardList.getAllNames())
      boardsList.addItem(boardname);
    boardsList.setSelectedItem(BoardList.getSelectedName());
    JDialogOk dlg = new JDialogOk("Select Existing FPGA Board") {
      public void okClicked() {
        String name = boardsList.getSelectedValue();
        AppPreferences.FPGA_SELECTED_BOARD.set(name);
        setBoard(BoardReader.read(BoardList.getSelectedPath()));
        currentFile = null;
      }
    };
    JPanel p = new JPanel();
    p.add(new JLabel("Select existing FPGA board:"));
    p.add(boardsList);
    dlg.getContentPane().add(p, BorderLayout.CENTER);
    dlg.pack();
    dlg.setVisible(true);
  }

  private void doLoad() {
    JFileChooser fc = JFileChoosers.create();
    fc.setDialogTitle("Choose XML board description");
    fc.setFileFilter(Loader.XML_FILTER);
    fc.setAcceptAllFileFilterUsed(false);
    int retval = fc.showOpenDialog(null);
    if (retval != JFileChooser.APPROVE_OPTION)
      return;
    File file = fc.getSelectedFile();
    setBoard(BoardReader.read(file.getPath()));
    currentFile = file;
  }

  private void setBoard(Board board) {
    if (board == null)
      return;
    name.setText(board.name);
    codename.setText(board.codename);
    fpga = board.fpga;
    ioComponents.clear();
    ioComponents.addAll(board.getIoComponents());
    image.setImage(board.image, board.imgFormat, board.imgBytes);
    sidebar.showIdle();
    defaultSynthesisTool = board.getDefaultSynthesisTool();
    defaultProgrammingTool = board.getDefaultProgrammingTool();
    toolchainNames.clear();
    toolchainCapabilities.clear();
    toolchainParams.clear();
    toolchainNames.addAll(board.getListedToolchains());
    for (String tcName : toolchainNames) {
      toolchainCapabilities.add(
          (board.synthesisEnabled(tcName) ? 1 : 0)
          + (board.programmingEnabled(tcName) ? 2 : 0));
      toolchainParams.add(new LinkedHashMap<>(board.getToolchainParams(tcName)));
    }
    setEnables();
    dirty = false;
  }

  private void setEnables() {
    save.setEnabled(image.getOriginalImage() != null && fpga != null && !name.getText().trim().isEmpty());
  }

  private void clear() {
    image.clear();
    ioComponents.clear();
    fpga = null;
    name.setText("");
    codename.setText("");
    selectedIO = null;
    sidebar.showIdle();
    defaultSynthesisTool = null;
    defaultProgrammingTool = null;
    toolchainNames.clear();
    toolchainCapabilities.clear();
    toolchainParams.clear();

    setEnables();
    currentFile = null;
    dirty = false;
    Projects.projectCleaned();
  }

  private static boolean isValidFilename(String name) {
    try {
      Path p = Path.of(name);
      // Path.of accepts almost anything; also check the filesystem rejects nothing
      p.toFile().getCanonicalPath();
      return p.getNameCount() == 1  // no path separators
        && !name.isEmpty();
    } catch (Exception e) {
      return false;
    }
  }

  private static String sanitizeFilename(String s) {
    // Replace illegal characters with underscore
    String result = s.replaceAll("[\\x00-\\x1f\\x7f/\\\\:*?\"<>|]", "_");

    // Collapse multiple underscores (cosmetic)
    result = result.replaceAll("_+", "_");

    // Strip leading/trailing dots, spaces, underscores (Windows dislikes leading dots too)
    result = result.replaceAll("^[._ ]+|[._ ]+$", "");

    // Windows reserved names: CON, PRN, AUX, NUL, COM1-9, LPT1-9
    if (result.matches("(?i)CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")) {
      result = "_" + result;
    }

    // Fallback if everything got stripped
    if (result.isEmpty()) result = "board";

    return result;
  }

  private File getSaveFile(String boardname, String codename) {
    if (codename.isEmpty())
      codename = boardname;
    String suggestedname = codename + ".xml";
    if (!isValidFilename(suggestedname))
      suggestedname = sanitizeFilename(codename) + ".xml";
    JFileChooser fc = JFileChoosers.create();
    fc.setDialogTitle("Choose file to save XML board description:");
    fc.setFileFilter(Loader.XML_FILTER);
    fc.setAcceptAllFileFilterUsed(false);
    fc.setSelectedFile(new File(suggestedname));
    int retval = fc.showSaveDialog(null);
    if (retval != JFileChooser.APPROVE_OPTION)
      return null;
    return fc.getSelectedFile();
  }

  @Override
  public void setVisible(boolean value) {
    if (value && MENU_MANAGER != null)
      MENU_MANAGER.frameOpened(this);
    if (!value)
      clear();
    super.setVisible(value);
  }

  public void reactivate() {
    open();
  }

  // Open the board editor and load the board identified by arg.  arg is
  // resolved flexibly: a known board name, a tagged path ("file|..." or
  // "jar|..."), a filesystem path (with or without .xml), or a bare filename
  // stem.  An empty or null arg opens a blank editor.
  public static void openWithBoard(String arg) {
    BoardEditor editor = getInstance();
    if (arg != null && !arg.isEmpty()) {
      String path = BoardList.getPathForArg(arg);
      if (path != null) {
        if (!editor.confirmClose()) return;
        editor.setBoard(BoardReader.read(path));
        editor.currentFile = path.startsWith("file|") ? new File(path.substring(5)) : null;
      } else {
        Errors.title("Warning").warn("No FPGA board found for: " + arg);
      }
    }
    editor.setVisible(true);
    editor.toFront();
  }

  public static void openWithPath(String path) {
    BoardEditor editor = getInstance();
    if (!editor.confirmClose()) return;
    editor.setBoard(BoardReader.read(path));
    editor.currentFile = new File(path);
    editor.setVisible(true);
    editor.toFront();
  }

  private static void add(JComponent dlg, GridBagConstraints c,
      String caption, JComponent input) {
    dlg.add(new JLabel(caption + " "), c);
    c.gridx++;
    dlg.add(input, c);
    c.gridx--;
    c.gridy++;
  }

  private void doChipsetDialog() {
    final JDialog dlg = new JDialog(this, "FPGA Chipset Properties");
    GridBagConstraints c = new GridBagConstraints();
    dlg.setLayout(new GridBagLayout());
    c.gridx = 0;
    c.gridy = 0;
    c.fill = GridBagConstraints.HORIZONTAL;

    final boolean ok[] = new boolean[] { false };
    JButton cancel = new JButton("Cancel");
    cancel.addActionListener((e) -> {
      ok[0] = false;
      dlg.setVisible(false);
    });
    JButton done = new JButton("OK");
    done.addActionListener((e) -> {
      ok[0] = true;
      dlg.setVisible(false);
    });

    JTextField rate = new JTextField(10);
    JComboBox<String> hz = new JComboBox<>(new String[] { "Hz", "kHz", "MHz", "GHz" });
    JTextField clkLoc = new JTextField();
    // JComboBox<InputBias> clkPull = new JComboBox<>(InputBias.OPTIONS);
    JComboBox<IoStandard> clkStandard = new JComboBox<>(IoStandard.OPTIONS);
    JComboBox<UnmentionedPinsBehavior> unmentionedBehavior = new JComboBox<>(UnmentionedPinsBehavior.OPTIONS);
    JTextField jtagPos = new JTextField("1");
    JComboBox<String> vendor = new JComboBox<>(VENDORS.keySet().toArray(new String[0]));
    //vendor.setEditable(true);
    JTextField family = new JTextField();
    JTextField part = new JTextField();
    JTextField speed = new JTextField();
    JTextField pkg = new JTextField();
    JTextField flashName = new JTextField();
    JTextField flashPos = new JTextField("2");

    if (fpga == null) {
      rate.setText("50");
      hz.setSelectedIndex(2);
      // clkPull.setSelectedIndex(0);
      clkStandard.setSelectedIndex(0);
      unmentionedBehavior.setSelectedIndex(0); // UnmentionedPinBehavior.UNSPECIFIED
      vendor.setSelectedIndex(0);
    } else {
      // FIXME reorder these
      jtagPos.setText(""+fpga.JTAGPos);
      vendor.setSelectedItem(vendorDisplayName(fpga.Vendor));
      family.setText(fpga.Technology);
      part.setText(fpga.Part);
      speed.setText(fpga.SpeedGrade);
      pkg.setText(fpga.Package);
      String numpart = "50.0";
      String unit = "Hz";
      String str = fpga.ClockSpeed.trim();
      try { double d = Double.parseDouble(str); numpart = (new BigDecimal(d)).toString(); } 
      catch (Exception e) {
      for (int i = hz.getItemCount() - 1; i >= 0; i--) { // reverse: do Hz last
        String u = hz.getItemAt(i);
	        if (str.toLowerCase().endsWith(u.toLowerCase())) {
          numpart = str.substring(0, str.length() - u.length()).trim();
          unit = u;
          break;
        }
      }
      }
      rate.setText(numpart);
      hz.setSelectedItem(unit);
      clkLoc.setText(fpga.ClockPinLocation);
      // clkPull.setSelectedItem(fpga.ClockPullBehavior);
      clkStandard.setSelectedItem(fpga.ClockIOStandard);
      unmentionedBehavior.setSelectedItem(fpga.UnmentionedPinsBehaviorHint);
      // FIXME, split into separate Flash section
      flashName.setText(fpga.FlashName);
      flashPos.setText(""+fpga.FlashPos);
    }

    JPanel freqPanel = new JPanel();
    freqPanel.setLayout(new GridBagLayout());
    freqPanel.add(rate, c);
    c.gridx++;
    freqPanel.add(hz, c);

    JPanel clockPanel = new JPanel();
    clockPanel.setLayout(new GridBagLayout());
    c.gridx = 0;
    c.gridy = 0;
    add(clockPanel, c, "Clock frequency:", freqPanel);
    add(clockPanel, c, "Clock pin FPGA location:", clkLoc);
    // add(clockPanel, c, "Clock pin pull behavior:", clkPull);
    add(clockPanel, c, "Clock pin I/O standard:", clkStandard);
    add(clockPanel, c, "Other FPGA pin behavior:", unmentionedBehavior);
    add(clockPanel, c, "FPGA position in JTAG chain:", jtagPos);

    JPanel devPanel = new JPanel();
    devPanel.setLayout(new GridBagLayout());
    c.gridx = 0;
    c.gridy = 0;
    add(devPanel, c, "FPGA vendor:", vendor);
    add(devPanel, c, "FPGA family:", family);
    add(devPanel, c, "FPGA part:", part);
    add(devPanel, c, "FPGA speed grade:", speed);
    add(devPanel, c, "FPGA package:", pkg);
    add(devPanel, c, "Flash name:", flashName);
    add(devPanel, c, "Flash position in JTAG chain:", flashPos);

    c.gridx = 0;
    c.gridy = 0;
    c.fill = GridBagConstraints.NORTH;
    dlg.add(clockPanel, c);

    c.gridx = 1;
    c.gridy = 0;
    c.fill = GridBagConstraints.NORTH;
    dlg.add(devPanel, c);

    c.gridx = 0;
    c.gridy = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    dlg.add(cancel, c);

    c.gridx = 1;
    c.gridy = 1;
    c.fill = GridBagConstraints.HORIZONTAL;
    dlg.add(done, c);

    dlg.pack();
    dlg.setLocationRelativeTo(this);
    dlg.setModal(true);
    dlg.setResizable(false);
    dlg.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
    dlg.setAlwaysOnTop(false);

    for (;;) {
      dlg.setVisible(true);
      if (!ok[0])
        break;
      //long freq = getFrequency(rate.getText().trim(), hz.getSelectedItem().toString());	// old
      String freqString = rate.getText().trim() + " " + hz.getSelectedItem();
      double f_clk = 50;
      try {
    	  f_clk = Chipset.freqFromString(freqString); 
      } catch (Exception e) {
    	  Errors.title("Invalid clock frequency ("+e.getMessage()+")");
      }
      long freq = (long) f_clk;
      if (freq == 0) {
        Errors.title("Error").show("Please specify a clock frequency.");
      } else if (freq == -1) {
        Errors.title("Error").show("Clock frequency must be a multiple of 1 Hz.");
      } else if (freq < 0) {
        Errors.title("Error").show("Invalid clock frequency.");
      } else if (clkLoc.getText().isEmpty()) {
        Errors.title("Error").show("Please specify clock pin FPGA location.");
      } else if (family.getText().isEmpty()) {
        Errors.title("Error").show("Please specify FPGA family.");
      } else if (part.getText().isEmpty()) {
        Errors.title("Error").show("Please specify FPGA part.");
      } else if (speed.getText().isEmpty()) {
        Errors.title("Error").show("Please specify FPGA speed grade.");
      } else if (pkg.getText().isEmpty()) {
        Errors.title("Error").show("Please specify FPGA package.");
      } else {
        HashMap<String, String> params = new HashMap<>();
        params.put("Clock/frequency", ""+freqString);
        params.put("Clock/pin", clkLoc.getText());
        params.put("Clock/ioStandard", ""+clkStandard.getSelectedItem());
        String v = (String)vendor.getSelectedItem();
        params.put("Chip/vendor", ""+VENDORS.getOrDefault(v, v));
        params.put("Chip/family", family.getText() );
        params.put("Chip/part", part.getText());
        params.put("Chip/speedGrade", speed.getText());
        params.put("Chip/package", pkg.getText());
        params.put("JTAG/pos", jtagPos.getText());
        params.put("FLASH/pos", flashPos.getText());
        params.put("Flash/name", flashName.getText());
        params.put("UnmentionedPins/behavior", ""+unmentionedBehavior.getSelectedItem());
        try {
          fpga = new Chipset(params);
          break;
        } catch (Exception e) {
          Errors.title("Error").show("Invalid chipset parameters: " + e.getMessage(), e);
        }
      }
    }
    dlg.dispose();
    setEnables();
    markDirty();
  }

  private void doToolchainsDialog() {
    final JDialog dlg = new JDialog(this, "Configure Toolchains");
    dlg.setLayout(new BorderLayout());
    dlg.setModal(true);
    dlg.setResizable(true);
    dlg.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);
    
    ButtonGroup defaultSynthGroup = new ButtonGroup();
    ButtonGroup defaultProgGroup = new ButtonGroup();

    // Per-toolchain UI state, bundled together.
    class Entry {
      JPanel panel;
      JTextField nameField = new JTextField(20);
      OptionalRadioButton defaultSynthRadio = new OptionalRadioButton("default for synthesis", defaultSynthGroup);
      OptionalRadioButton defaultProgRadio = new OptionalRadioButton("default for programming", defaultProgGroup);
      JCheckBox synthCheck = new JCheckBox("Use for synthesis", true);
      JCheckBox progCheck  = new JCheckBox("Use for programming", true);
      JTextArea paramArea  = new JTextArea(4, 30);
      Entry() { paramArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12)); }
    }

    JPanel scrollContent = new JPanel();
    scrollContent.setLayout(new BoxLayout(scrollContent, BoxLayout.PAGE_AXIS));
    scrollContent.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

    ArrayList<Entry> entries = new ArrayList<>();

    // Builds a section panel for one Entry and appends it to the scroll content.
    Consumer<Entry> addEntry = entry -> {
      entry.panel = new JPanel();
      entry.panel.setLayout(new BoxLayout(entry.panel, BoxLayout.PAGE_AXIS));
      entry.panel.setBorder(BorderFactory.createCompoundBorder(
          BorderFactory.createEmptyBorder(4, 0, 4, 0),
          BorderFactory.createEtchedBorder()));

      JButton removeBtn = new JButton("Remove");
      JPanel nameRow = new JPanel(new BorderLayout(4, 0));
      nameRow.setBorder(BorderFactory.createEmptyBorder(4, 4, 2, 4));
      nameRow.add(new JLabel("Toolchain:"), BorderLayout.WEST);
      nameRow.add(entry.nameField, BorderLayout.CENTER);
      nameRow.add(removeBtn, BorderLayout.EAST);
      entry.panel.add(nameRow);

      JPanel radioRow = new JPanel(new GridLayout(1, 2));
      radioRow.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
      radioRow.add(entry.defaultSynthRadio);
      radioRow.add(entry.defaultProgRadio);
      entry.panel.add(radioRow);

      JPanel checkRow = new JPanel(new GridLayout(1, 2));
      checkRow.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
      checkRow.add(entry.synthCheck);
      checkRow.add(entry.progCheck);
      entry.panel.add(checkRow);

      JPanel paramLabelRow = new JPanel(new BorderLayout());
      paramLabelRow.setBorder(BorderFactory.createEmptyBorder(4, 8, 0, 4));
      paramLabelRow.add(new JLabel("Toolchain parameters (key: value, one per line):"), BorderLayout.WEST);
      entry.panel.add(paramLabelRow);

      JScrollPane paramScroll = new JScrollPane(entry.paramArea,
          JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
          JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
      JPanel paramPad = new JPanel(new BorderLayout());
      paramPad.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
      paramPad.add(paramScroll, BorderLayout.CENTER);
      entry.panel.add(paramPad);

      entries.add(entry);
      scrollContent.add(entry.panel);

      removeBtn.addActionListener(ev -> {
        entries.remove(entry);
        scrollContent.remove(entry.panel);
        entry.defaultSynthRadio.removeFromGroup();
        entry.defaultProgRadio.removeFromGroup();
        scrollContent.revalidate();
        scrollContent.repaint();
      });
    };

    // Populate from current member variables.
    for (int i = 0; i < toolchainNames.size(); i++) {
      Entry e = new Entry();
      String tcName = toolchainNames.get(i);
      e.nameField.setText(tcName);
      int cap = toolchainCapabilities.get(i);
      e.synthCheck.setSelected((cap & 1) != 0);
      e.progCheck.setSelected((cap & 2) != 0);
      Toolchain t = Toolchain.findToolchainByApproximateName(tcName);
      boolean knownTool = t != null;
      HashMap<String, String> stdParams = new HashMap<>();
      if (knownTool) {
        List<String[]> params = t.defaultParams(/*board*/);
        for (String[] kv : params)
          stdParams.put(kv[0], kv[1]);
      }
      StringBuilder sb = new StringBuilder();
      LinkedHashMap<String, String> params = toolchainParams.get(i);
      params.forEach((k, v) -> {
        sb.append(k).append(": ").append(v).append("\n");
        stdParams.remove(k);
      });
      if (stdParams.size() == 1)
        sb.append("# " + tcName + " also recognizes the following parameter.\n");
      else if (stdParams.size() > 1)
        sb.append("# " + tcName + " also recognizes the following parameters.\n");
      stdParams.forEach((k, v) ->
        sb.append("# ").append(k).append(": ").append(v).append("\n"));
      // sb.append("# Lines starting with hashtag are ignored.\n");
      e.paramArea.setText(sb.toString());
      addEntry.accept(e);
      if (toolchainNames.get(i).equals(defaultSynthesisTool))
        e.defaultSynthRadio.setSelected(true);
      if (toolchainNames.get(i).equals(defaultProgrammingTool))
        e.defaultProgRadio.setSelected(true);
    }

    // Wrap scrollContent at NORTH so it stays at its natural height;
    // the wrapper fills any leftover viewport space without stretching the entries.
    JPanel scrollWrapper = new JPanel(new BorderLayout());
    scrollWrapper.add(scrollContent, BorderLayout.NORTH);
    JScrollPane scroll = new JScrollPane(scrollWrapper,
        JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
        JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.setPreferredSize(new Dimension(520, 400));
    dlg.add(scroll, BorderLayout.CENTER);

    // Bottom buttons.
    JPanel bottomPanel = new JPanel();
    JButton addBtn  = new JButton("Add Toolchain");
    JButton doneBtn = new JButton("Done");
    bottomPanel.add(addBtn);
    bottomPanel.add(doneBtn);
    dlg.add(bottomPanel, BorderLayout.SOUTH);

    // "Add Toolchain": sub-dialog to pick a name, then append a new section.
    addBtn.addActionListener(ev -> {
      JDialog subDlg = new JDialog(dlg, "Add Toolchain");
      subDlg.setModal(true);
      subDlg.setLayout(new BorderLayout(8, 8));
      subDlg.setDefaultCloseOperation(JDialog.HIDE_ON_CLOSE);

      ArrayList<String> toolchainNames = new ArrayList<>();
      for (Toolchain t : Toolchain.getAllToolchains())
        toolchainNames.add(t.toolchainName);

      JComboBox<String> nameCombo = new JComboBox<>(toolchainNames.toArray(new String[0]));
      nameCombo.setEditable(true);
      JPanel pickPanel = new JPanel();
      pickPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
      pickPanel.add(new JLabel("Toolchain name:"));
      pickPanel.add(nameCombo);
      subDlg.add(pickPanel, BorderLayout.CENTER);

      JPanel subBtns = new JPanel();
      JButton okBtn     = new JButton("OK");
      JButton cancelBtn = new JButton("Cancel");
      subBtns.add(cancelBtn);
      subBtns.add(okBtn);
      subDlg.add(subBtns, BorderLayout.SOUTH);

      cancelBtn.addActionListener(e2 -> subDlg.setVisible(false));
      okBtn.addActionListener(e2 -> {
        String newName = (String) nameCombo.getSelectedItem();
        if (newName == null || newName.trim().isEmpty()) {
          Errors.title("Error").show("Please enter a toolchain name.");
          return;
        }
        newName = newName.trim();
        // FIXME: if newName equals an existing Entry nameField.getText(), then error out.
        subDlg.setVisible(false);
        Entry newEntry = new Entry();
        newEntry.nameField.setText(newName);

        Toolchain t = Toolchain.findToolchainByApproximateName(newName);
        boolean knownTool = t != null;
        newEntry.synthCheck.setSelected(!knownTool || t.canSynthesize);
        newEntry.progCheck.setSelected(!knownTool || t.canProgram);
        if (entries.isEmpty() && newEntry.synthCheck.isSelected())
          newEntry.defaultSynthRadio.setSelected(true);
        if (entries.isEmpty() && newEntry.progCheck.isSelected())
          newEntry.defaultProgRadio.setSelected(true);
        String msg = "";
        if (knownTool) {
          List<String[]> params = t.defaultParams(/*board*/);
          if (params.isEmpty())
            msg += "# "+newName+" has no known parameters.\n";
          else if (params.size() == 1)
            msg += "# "+newName+" has one known parameter, as follows.\n";
          else
            msg += "# "+newName+" has " + params.size() + " known parameters, as follows.\n";
          for (String[] kv : params)
            msg += "# " + kv[0] + ": " + kv[1] + "\n";
        }
        // msg += "# Lines starting with hashtag are ignored.\n";
        newEntry.paramArea.setText(msg);
        addEntry.accept(newEntry);
        scrollContent.revalidate();
        scrollContent.repaint();
      });

      subDlg.pack();
      subDlg.setLocationRelativeTo(dlg);
      subDlg.setVisible(true);
    });

    // "Done": validate param areas, then transfer everything back to member vars.
    doneBtn.addActionListener(ev -> {
      // Validate first; bail on the first error.
      for (Entry entry : entries) {
        String tcName = entry.nameField.getText().trim();
        LinkedHashMap<String, String> seen = new LinkedHashMap<>();
        int lineNum = 0;
        for (String line : entry.paramArea.getText().split("\n", -1)) {
          lineNum++;
          line = line.trim();
          if (line.isEmpty() || line.startsWith("#")) continue;
          int colon = line.indexOf(':');
          if (colon < 0) {
            Errors.title("Error").show("Line " + lineNum + " of \"" + tcName
                + "\" parameters is missing a colon:\n  " + line);
            return;
          }
          String key = line.substring(0, colon).trim();
          if (key.isEmpty()) {
            Errors.title("Error").show("Line " + lineNum + " of \"" + tcName
                + "\" parameters has an empty key:\n  " + line);
            return;
          }
          if (seen.containsKey(key)) {
            Errors.title("Error").show("Duplicate key \"" + key + "\" in \""
                + tcName + "\" parameters.");
            return;
          }
          seen.put(key, "");
        }
      }

      // All valid — write back to member variables.
      toolchainNames.clear();
      toolchainCapabilities.clear();
      toolchainParams.clear();
      defaultSynthesisTool = null;
      defaultProgrammingTool = null;
      for (Entry entry : entries) {
        String tcName = entry.nameField.getText().trim();
        toolchainNames.add(tcName);
        int cap = 0;
        if (entry.synthCheck.isSelected()) cap |= 1;
        if (entry.progCheck.isSelected())  cap |= 2;
        toolchainCapabilities.add(cap);
        LinkedHashMap<String, String> parsed = new LinkedHashMap<>();
        for (String line : entry.paramArea.getText().split("\n", -1)) {
          if (line.trim().isEmpty() || line.trim().startsWith("#")) continue;
          int colon = line.indexOf(':');
          parsed.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
        }
        toolchainParams.add(parsed);
        if (entry.defaultSynthRadio.isSelected())
          defaultSynthesisTool = tcName;
        if (entry.defaultProgRadio.isSelected())
          defaultProgrammingTool = tcName;
      }
      dlg.setVisible(false);
      markDirty();
    });

    dlg.pack();
    dlg.setLocationRelativeTo(this);
    dlg.setVisible(true);
    dlg.dispose();
  }

  private long getFrequency(String str, String speed) {
    long num = 0;
    long multiplier = 1;
    boolean dec_mult = false;

    if (speed.equals("kHz"))
      multiplier = 1000;
    else if (speed.equals("MHz"))
      multiplier = 1000000;
    else if (speed.equals("GHz"))
        multiplier = 1000000000;
    
    for (int i = 0; i < str.length(); i++) {
      char c = str.charAt(i);
      if (c >= '0' && c <= '9') {
        num *= 10;
        num += (c - '0');
        if (dec_mult) {
          multiplier /= 10;
          if (multiplier == 0)
            return -1;
        }
      } else if (!dec_mult && c == '.') {
        dec_mult = true;
      } else {
        return -2;
      }
    }
    return num * multiplier;
  }

  private static final FileFilter PNG_JPG_FILTER =
      Loader.makeFileFilter(S.unlocalized("Images (*.png, *.jpg, ...)"),
          ".png", ".jpg", ".jpeg", ".jpe", ".jfi", ".jfif", ".jfi");

  public void doChangeImage() {
    JFileChooser fc = JFileChoosers.create();
    fc.setDialogTitle("Select FPGA Board Picture");
    fc.setFileFilter(PNG_JPG_FILTER);
    fc.setAcceptAllFileFilterUsed(false);
    int retval = fc.showOpenDialog(null);
    if (retval != JFileChooser.APPROVE_OPTION)
      return;
    File file = fc.getSelectedFile();
    try {
      image.setImage(file);
      clearSelection();
      // ensure all I/O boxes are within bounds
      int fixed = 0;
      int removed = 0;
      int iw = image.getOriginalImage().getWidth(null);
      int ih = image.getOriginalImage().getHeight(null);
      for (int i = 0; i < ioComponents.size(); i++) {
        BoardIO io = ioComponents.get(i);
        int w = Math.max(3, Math.min(io.rect.width, iw));
        int h = Math.max(3, Math.min(io.rect.height, ih));
        int x = Math.max(0, Math.min(io.rect.x, iw - w));
        int y = Math.max(0, Math.min(io.rect.y, ih - h));
        Bounds newRect = Bounds.create(x, y, w, h);
        if (io.rect.equals(newRect))
          continue;
        boolean overlaps = false;
        for (int j = 0; j < ioComponents.size() && !overlaps; j++) {
          BoardIO io0 = ioComponents.get(j);
          overlaps = io0.rect.overlaps(newRect);
        }
        if (overlaps) {
          removed++;
          ioComponents.remove(io);
          i--;
        } else {
          fixed++;
          BoardIO newIO = new BoardIO(io, newRect);
          ioComponents.set(i, newIO);
        }
      }
      setEnables();
      markDirty();
      if (fixed + removed > 0) {
        Errors.title("Warning").show("Some I/O Components fell outside the bounds of the new image, so "
            + (fixed == 0 ? "" : fixed == 1 ? "1 was moved, " : fixed + " were moved, ")
            + (removed == 0 ? "none were deleted." : removed == 1 ? "1 was deleted." : removed + " were deleted."));
      }
    } catch (IOException ex) {
      Errors.title("Error").show("Error loading image", ex);
    }
  }

  public BoardIO findBoardIO(int x, int y) {
    for (BoardIO io : ioComponents)
      if (io.rect.contains(x, y))
        return io;
    return null;
  }

  public void doRectSelectDialog(Bounds rect) {
    for (BoardIO io : ioComponents) {
      if (io.rect.overlaps(rect)) {
        Errors.title("Error").show("Please ensure rectangles do not overlap.");
        return;
      }
    }
    sidebar.showNewRect(rect);
  }

  public void doBoardIODialog(BoardIO io) {
    if (io != null)
      sidebar.showEditIO(io);
    else
      sidebar.showIdle();
  }

  public void clearSelection() {
    sidebar.showIdle();
  }

  public void moveSelectedIO(int newX, int newY) {
    if (selectedIO == null) return;
    sidebar.moveEditingIO(newX, newY);
  }

  // Sidebar panel shown to the right of the board image.
  // Shows instructions when idle; shows I/O component properties when a rect
  // is drawn or an existing component is clicked. Changes apply immediately.
  private class IOSidebarPanel extends JPanel {

    private static final String IDLE = "idle", EDIT = "edit";
    private final CardLayout cards = new CardLayout();

    private BoardIO editingIO = null;
    private Bounds pendingNewRect = null; // set only while creating a brand-new IO
    private boolean updating = false;

    // Type selector and variable-width controls
    private JComboBox<BoardIO.Type> typeCombo;
    private JPanel sizeOrientPanel;
    private JComboBox<Integer> widthCombo;
    private JComboBox<String> orientCombo;

    // Pin location fields (rebuilt when type/width changes)
    private JPanel pinInner;
    private JTextField[] pinFields = new JTextField[0];

    // Property fields
    private final JTextField labelField = new JTextField();
    private final JTextField xField = new JTextField(4);
    private final JTextField yField = new JTextField(4);
    private final JTextField wField = new JTextField(4);
    private final JTextField hField = new JTextField(4);
    private final JComboBox<IoStandard> standardCombo = new JComboBox<>(IoStandard.OPTIONS);
    private final JComboBox<DriveStrength> strengthCombo = new JComboBox<>(DriveStrength.OPTIONS);
    private final JComboBox<IdleBehavior> idleCombo = new JComboBox<>(IdleBehavior.OPTIONS);
    private final JComboBox<InputBias> biasCombo = new JComboBox<>(InputBias.OPTIONS);
    private final JComboBox<PinActivity> activityCombo = new JComboBox<>(PinActivity.OPTIONS);

    // Rows shown/hidden based on type
    private JPanel strengthRow; // bidir/output only
    private JPanel idleRow; // bidir/output only
    private JPanel biasRow; // input/bidir only
    private JPanel activityRow; // anything but Pin

    IOSidebarPanel() {
      setLayout(cards);
      setPreferredSize(new Dimension(300, Board.STD_IMG_HEIGHT));
      setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Color.GRAY));

      // Idle card
      JPanel idleCard = new JPanel(new BorderLayout());
      JLabel hint = new JLabel(
          "<html><center><i>Draw rectangles on the<br>"
          + "picture to define<br>I/O components.</i></center></html>");
      hint.setHorizontalAlignment(JLabel.CENTER);
      idleCard.add(hint, BorderLayout.CENTER);
      add(idleCard, IDLE);

      add(buildEditCard(), EDIT);
      cards.show(this, IDLE);
    }

    private JPanel buildEditCard() {
      JPanel editCard = new JPanel(new BorderLayout(0, 4));
      editCard.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

      // --- Top: type selector and optional size/orientation ---
      JPanel topPanel = new JPanel();
      topPanel.setLayout(new BoxLayout(topPanel, BoxLayout.PAGE_AXIS));
      // topPanel.setBorder(BorderFactory.createTitledBorder("I/O Component Type"));

      typeCombo = new JComboBox<>(BoardIO.PhysicalTypes.toArray(new BoardIO.Type[0]));
      typeCombo.setRenderer(new DefaultListCellRenderer() {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object val,
            int idx, boolean sel, boolean focus) {
          super.getListCellRendererComponent(list, val, idx, sel, focus);
          if (val instanceof BoardIO.Type)
            setText(((BoardIO.Type) val).getDescription());
          return this;
        }
      });
      typeCombo.addActionListener(e -> { if (!updating) onTypeChanged(); });
      topPanel.add(makeRow("Type:", typeCombo));

      sizeOrientPanel = new JPanel();
      sizeOrientPanel.setLayout(new BoxLayout(sizeOrientPanel, BoxLayout.PAGE_AXIS));
      widthCombo = new JComboBox<>();
      widthCombo.addActionListener(e -> { if (!updating) onWidthChanged(); });
      orientCombo = new JComboBox<>();
      for (PinOrdering po : PinOrdering.OPTIONS)
        orientCombo.addItem(po.desc);
      orientCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });
      sizeOrientPanel.add(makeRow("Size:", widthCombo));
      sizeOrientPanel.add(makeRow("Orientation:", orientCombo));
      sizeOrientPanel.setVisible(false);
      topPanel.add(sizeOrientPanel);

      editCard.add(topPanel, BorderLayout.NORTH);

      // --- Center: scrollable pin locations and properties ---
      JPanel propsPanel = new JPanel();
      propsPanel.setLayout(new BoxLayout(propsPanel, BoxLayout.PAGE_AXIS));

      // Pin locations section (rebuilt dynamically)
      JPanel pinSection = new JPanel(new BorderLayout());
      //pinSection.setBorder(BorderFactory.createTitledBorder("FPGA Pin Locations"));
      pinInner = new JPanel();
      pinInner.setLayout(new BoxLayout(pinInner, BoxLayout.PAGE_AXIS));
      pinSection.add(pinInner, BorderLayout.CENTER);
      propsPanel.add(pinSection);

      // Properties section
      JPanel propSection = new JPanel(new BorderLayout());
      // propSection.setBorder(BorderFactory.createTitledBorder("Properties"));
      JPanel propInner = new JPanel();
      propInner.setLayout(new BoxLayout(propInner, BoxLayout.PAGE_AXIS));

      FocusAdapter applyOnFocus = new FocusAdapter() {
        @Override public void focusLost(FocusEvent e) {
          if (!updating) applyCurrentValues();
        }
      };
      labelField.addFocusListener(applyOnFocus);
      xField.addFocusListener(applyOnFocus);
      yField.addFocusListener(applyOnFocus);
      wField.addFocusListener(applyOnFocus);
      hField.addFocusListener(applyOnFocus);
      standardCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });
      strengthCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });
      idleCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });
      biasCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });
      activityCombo.addActionListener(e -> { if (!updating) applyCurrentValues(); });

      propInner.add(makeRow("Label:", labelField));

      JPanel geoGrid = new JPanel(new GridLayout(2, 4, 2, 2));
      geoGrid.add(new JLabel(" X:"));
      geoGrid.add(xField);
      geoGrid.add(new JLabel(" Y:"));
      geoGrid.add(yField);
      geoGrid.add(new JLabel(" W:"));
      geoGrid.add(wField);
      geoGrid.add(new JLabel(" H:"));
      geoGrid.add(hField);
      propInner.add(geoGrid);

      propInner.add(makeRow("I/O Std:", standardCombo));

      strengthRow = makeRow("Strength:", strengthCombo);
      propInner.add(strengthRow);

      biasRow = makeRow("Bias:", biasCombo);
      propInner.add(biasRow);

      activityRow = makeRow("Polarity:", activityCombo);
      propInner.add(activityRow);

      idleRow = makeRow("If unmapped:", idleCombo);
      propInner.add(idleRow);

      propSection.add(propInner, BorderLayout.CENTER);
      propsPanel.add(propSection);

      JScrollPane scroll = new JScrollPane(propsPanel,
          JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
          JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
      editCard.add(scroll, BorderLayout.CENTER);

      // --- Bottom: delete button ---
      JButton deleteBtn = new JButton("Delete Component");
      deleteBtn.addActionListener(e -> deleteCurrentIO());
      editCard.add(deleteBtn, BorderLayout.SOUTH);

      return editCard;
    }

    private JPanel makeRow(String label, JComponent field) {
      JPanel row = new JPanel(new BorderLayout(4, 0));
      row.add(new JLabel(label), BorderLayout.WEST);
      row.add(field, BorderLayout.CENTER);
      return row;
    }

    void showIdle() {
      if (editingIO != null)
        applyCurrentValues(); // flush any pending text-field edits before clearing
      editingIO = null;
      pendingNewRect = null;
      selectedIO = null;
      cards.show(this, IDLE);
      image.repaint();
    }

    void showNewRect(Bounds rect) {
      if (editingIO != null)
        applyCurrentValues(); // flush pending edits for the previous IO
      editingIO = null;
      pendingNewRect = rect;
      selectedIO = null;

      updating = true;
      try {
        typeCombo.setSelectedIndex(0);
        BoardIO.Type type = (BoardIO.Type) typeCombo.getSelectedItem();
        boolean needsSize = type.variableWidth;
        boolean needsOrient = type.orientable;
        sizeOrientPanel.setVisible(needsSize || needsOrient);
        if (needsSize || needsOrient) {
          populateWidthCombo(type, null);
          widthCombo.setEnabled(needsSize);
          populateOrientCombo(type, null, rect);
          orientCombo.setEnabled(needsOrient);
        }
        labelField.setText("");
        xField.setText("" + rect.x);
        yField.setText("" + rect.y);
        wField.setText("" + rect.width);
        hField.setText("" + rect.height);
        standardCombo.setSelectedItem(IoStandard.DEFAULT);
        strengthCombo.setSelectedItem(DriveStrength.DEFAULT);
        idleCombo.setSelectedItem(IdleBehavior.DEFAULT);
        biasCombo.setSelectedItem(InputBias.DEFAULT);
        activityCombo.setSelectedItem(PinActivity.DEFAULT);
        rebuildPinPanel(type, type.defWidth, null);
        updateConditionalRows(type);
      } finally {
        updating = false;
      }

      cards.show(this, EDIT);
      applyCurrentValues(); // creates the initial IO immediately
    }

    void moveEditingIO(int newX, int newY) {
      if (editingIO == null || image.getOriginalImage() == null) return;
      int x = Math.max(0, Math.min(newX, image.getOriginalImage().getWidth(null) - editingIO.rect.width));
      int y = Math.max(0, Math.min(newY, image.getOriginalImage().getHeight(null) - editingIO.rect.height));
      // Build the moved IO directly from the last-committed editingIO — never read
      // the text fields here, so a partially-typed value can't be accidentally committed.
      Bounds newRect = Bounds.create(x, y, editingIO.rect.width, editingIO.rect.height);
      BoardIO newIO = new BoardIO(editingIO, newRect);
      int idx = ioComponents.indexOf(editingIO);
      if (idx >= 0) ioComponents.set(idx, newIO);
      editingIO = newIO;
      selectedIO = newIO;
      markDirty();
      // Update only the position fields (suppress listeners to avoid applyCurrentValues)
      updating = true;
      xField.setText("" + x);
      yField.setText("" + y);
      updating = false;
      image.repaint();
    }

    void showEditIO(BoardIO io) {
      if (editingIO != null && editingIO != io)
        applyCurrentValues(); // flush pending edits for the previous IO before switching
      pendingNewRect = null;
      editingIO = io;
      selectedIO = io;

      updating = true;
      try {
        typeCombo.setSelectedItem(io.type);
        boolean needsSize = io.type.variableWidth;
        boolean needsOrient = io.type.orientable;
        sizeOrientPanel.setVisible(needsSize || needsOrient);
        if (needsSize || needsOrient) {
          populateWidthCombo(io.type, io.width);
          widthCombo.setEnabled(needsSize);
          populateOrientCombo(io.type, io.orientation, io.rect);
          orientCombo.setEnabled(needsOrient);
        }
        labelField.setText(io.label != null ? io.label : "");
        xField.setText("" + io.rect.x);
        yField.setText("" + io.rect.y);
        wField.setText("" + io.rect.width);
        hField.setText("" + io.rect.height);
        standardCombo.setSelectedItem(io.standard);
        strengthCombo.setSelectedItem(io.strength);
        idleCombo.setSelectedItem(io.idle);
        biasCombo.setSelectedItem(io.bias);
        activityCombo.setSelectedItem(io.activity);
        rebuildPinPanel(io.type, io.width, io);
        updateConditionalRows(io.type);
      } finally {
        updating = false;
      }

      cards.show(this, EDIT);
      image.repaint();
    }

    private void populateWidthCombo(BoardIO.Type type, Integer selected) {
      widthCombo.removeAllItems();
      if (selected == null)
        selected = type.defWidth;
      for (int i = type.minWidth; i <= type.maxWidth; i++)
        widthCombo.addItem(i);
      widthCombo.setSelectedItem(selected);
    }

    private void populateOrientCombo(BoardIO.Type type, PinOrdering orient, Bounds rect) {
      if (orient == null)
        orient = type.defaultPinOrdering(rect);
      if (orient == null)
        return;
      orientCombo.removeAllItems();
      for (PinOrdering po : PinOrdering.OPTIONS)
        orientCombo.addItem(po.desc);
      orientCombo.setSelectedItem(orient.desc);
    }

    private void updateConditionalRows(BoardIO.Type type) {
      strengthRow.setVisible(type.canOutput);
      idleRow.setVisible(type.canOutput);
      biasRow.setVisible(type.canInput);
      // FIXME: why can't the Pin types have a polarity?
      activityRow.setVisible(!type.alwaysActiveHigh());
    }

    private void rebuildPinPanel(BoardIO.Type type, int width, BoardIO io) {
      pinInner.removeAll();
      String[] labels = type.pinLabels(width);
      pinFields = new JTextField[width];
      FocusAdapter applyOnFocus = new FocusAdapter() {
        @Override public void focusLost(FocusEvent e) {
          if (!updating) applyCurrentValues();
        }
      };
      for (int i = 0; i < width; i++) {
        pinFields[i] = new JTextField();
        if (io != null && io.pins != null && i < io.pins.length && io.pins[i] != null)
          pinFields[i].setText(io.pins[i]);
        pinFields[i].addFocusListener(applyOnFocus);
        pinInner.add(makeRow(labels[i] + ":", pinFields[i]));
      }
      pinInner.revalidate();
      pinInner.repaint();
    }

    private void onTypeChanged() {
      BoardIO.Type type = (BoardIO.Type) typeCombo.getSelectedItem();
      if (type == null || editingIO == null) return;
      Bounds rect = editingIO.rect;

      updating = true;
      try {
        boolean needsSize = type.variableWidth;
        boolean needsOrient = type.orientable;
        sizeOrientPanel.setVisible(needsSize || needsOrient);
        if (needsSize || needsOrient) {
          populateWidthCombo(type, null);
          widthCombo.setEnabled(needsSize);
          populateOrientCombo(type, null, rect);
          orientCombo.setEnabled(needsOrient);
        }
        String pinVals[] = new String[pinFields.length];
        for (int i = 0; i < pinFields.length; i++)
          pinVals[i] = pinFields[i].getText();
        rebuildPinPanel(type, type.defWidth, null);
        for (int i = 0; i < pinFields.length && i < pinVals.length; i++)
          pinFields[i].setText(pinVals[i]);
        updateConditionalRows(type);
      } finally {
        updating = false;
      }

      applyCurrentValues();
    }

    private void onWidthChanged() {
      BoardIO.Type type = (BoardIO.Type) typeCombo.getSelectedItem();
      if (type == null || widthCombo.getSelectedItem() == null) return;
      int width = (Integer) widthCombo.getSelectedItem();

      updating = true;
      try {
        rebuildPinPanel(type, width, editingIO);
      } finally {
        updating = false;
      }

      applyCurrentValues();
    }

    private void applyCurrentValues() {
      if (image.getOriginalImage() == null) return;
      BoardIO.Type type = (BoardIO.Type) typeCombo.getSelectedItem();
      if (type == null) return;

      // If neither editingIO nor pendingNewRect is set this is a stale focusLost
      // firing after showIdle() cleared the selection — ignore it.
      Bounds refRect = editingIO != null ? editingIO.rect : pendingNewRect;
      if (refRect == null) return;
      // We are assuming refRect is valid, i.e. falls within bounds of image:
      // editingIO came from existing i/o component, which should be valid;
      // and pendingNewRect should have been checked by BoardPanel.

      // Parse geometry, or fall back to existing value on invalid input
      int iw = image.getOriginalImage().getWidth(null);
      int ih = image.getOriginalImage().getHeight(null);
      int x = -1, y = -1, w = -1, h = -1;
      try { w = Integer.parseInt(wField.getText().trim()); } catch (NumberFormatException e) { }
      try { h = Integer.parseInt(hField.getText().trim()); } catch (NumberFormatException e) { }
      try { x = Integer.parseInt(xField.getText().trim()); } catch (NumberFormatException e) { }
      try { y = Integer.parseInt(yField.getText().trim()); } catch (NumberFormatException e) { }
      boolean badW = false, badH = false, badX = false, badY = false;
      if (w < 3 || w > iw) { // width is garbage, even by itself
        w = refRect.width;
        badW = true;
      }
      if (x < 0 || x >= iw - 3) { // x is garbage, even by itself
        x = refRect.x;
        badX = true;
      }
      if (x + w > iw) { // together x+w are invalid
        x = refRect.x;
        w = refRect.width;
        badX = badW = true;
      }
      if (h < 3 || h > ih) { // height is garbage, even by itself
        h = refRect.height;
        badH = true;
      }
      if (y < 0 || y >= ih - 3) { // y is garbage, even by itself
        y = refRect.y;
        badY = true;
      }
      if (y + h > ih) { // together y+h are invalid
        y = refRect.y;
        h = refRect.height;
        badY = badH = true;
      }
      xField.setBackground(badX ? ERROR_BG : DEFAULT_BG);
      yField.setBackground(badY ? ERROR_BG : DEFAULT_BG);
      wField.setBackground(badW ? ERROR_BG : DEFAULT_BG);
      hField.setBackground(badH ? ERROR_BG : DEFAULT_BG);
      Bounds rect = Bounds.create(x, y, w, h);

      // Width and orientation (only for DIPSwitch / LEDBar / Ribbon)
      boolean needsSize = type.variableWidth;
      boolean needsOrient = type.orientable;
      int width = needsSize && widthCombo.getSelectedItem() != null
          ? (Integer) widthCombo.getSelectedItem() : type.defWidth;
      PinOrdering orient = needsOrient && orientCombo.getSelectedItem() != null
          ? PinOrdering.get((String) orientCombo.getSelectedItem()) : null;

      // Collect pin locations (may be empty strings while user is still typing)
      String[] pins = new String[width];
      for (int i = 0; i < width; i++)
        pins[i] = (i < pinFields.length && pinFields[i] != null)
            ? pinFields[i].getText().trim() : "";

      // Label (null if empty)
      String lbl = labelField.getText().trim();
      if (lbl.isEmpty()) lbl = null;

      // Other properties, conditioned on type
      IoStandard std = (IoStandard) standardCombo.getSelectedItem();
      DriveStrength strength = type.canOutput ? (DriveStrength) strengthCombo.getSelectedItem() : null;
      IdleBehavior idle = type.canOutput ? (IdleBehavior) idleCombo.getSelectedItem() : null;
      InputBias bias = type.canInput ? (InputBias) biasCombo.getSelectedItem() : null;
      PinActivity activity;
      if (type.alwaysActiveHigh())
        activity = PinActivity.ACTIVE_HIGH;
      else
        activity = (PinActivity) activityCombo.getSelectedItem();

      // Build the new IO object and update the list
      BoardIO newIO = new BoardIO(type, width, lbl, rect,
          std, bias, activity, strength, idle, orient, pins);

      if (editingIO != null) {
        int idx = ioComponents.indexOf(editingIO);
        if (idx >= 0)
          ioComponents.set(idx, newIO);
        else
          ioComponents.add(newIO);
      } else {
        // pendingNewRect != null: first time this new IO is being committed
        ioComponents.add(newIO);
        pendingNewRect = null;
      }
      editingIO = newIO;
      selectedIO = newIO;
      markDirty();

      image.repaint();
    }

    private void deleteCurrentIO() {
      if (editingIO != null)
        ioComponents.remove(editingIO);
      editingIO = null;
      selectedIO = null;
      markDirty();
      cards.show(this, IDLE);
      image.repaint();
    }
  }

  public static class PlaceholderTextField extends JTextField {
    private Supplier<String> placeholder;

    public PlaceholderTextField(int cols, Supplier<String> placeholder) {
      super(cols);
      this.placeholder = placeholder;
    }

    @Override
    protected void paintComponent(Graphics g) {
      super.paintComponent(g);
      if (getText().isEmpty()) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setColor(Color.GRAY);
        g2.setFont(getFont().deriveFont(Font.ITALIC));
        Insets ins = getInsets();
        FontMetrics fm = g2.getFontMetrics();
        int x = ins.left;
        int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
        g2.drawString(placeholder.get(), x, y);
        g2.dispose();
      }
    }
  }


  private static class OptionalRadioButton extends JRadioButton {

    private ButtonGroup group;

    public OptionalRadioButton(String text, ButtonGroup g) {
      super(text);
      group = g;
      group.add(this);
    }

    @Override
    protected void processMouseEvent(MouseEvent e) {
      if (e.getID() == MouseEvent.MOUSE_PRESSED && isSelected()) {
        if (group != null)
          group.clearSelection();
        return; // suppress the event so button doesn't re-select
      }
      super.processMouseEvent(e);
    }

    public void removeFromGroup() {
      group.remove(this);
      group = null;
    }

  }

}
