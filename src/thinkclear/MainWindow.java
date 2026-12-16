package thinkclear;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeExpansionListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.Highlighter;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

import thinkclear.TextAnalyzer.Span;

/**
 * 主視窗：左邊是文字（自動上色），右邊是提示清單、追問清單、生詞本、我的詞庫、紀錄。
 *
 * 兩種讀法：
 * <ul>
 * <li>邊看邊分析（預設）：一次看一段，右邊只列這一段的提示；看不懂的地方選取後按 Ctrl+D。</li>
 * <li>一次掃描：右邊列出整篇的提示，點一下就跳到那個位置。</li>
 * </ul>
 */
public class MainWindow extends JFrame {

	private static final long serialVersionUID = 1L;

	/** 使用者對一個提示的判斷 */
	public enum Decision {
		UNDECIDED, KNOWN, UNKNOWN
	}

	private static final String FONT = "Microsoft JhengHei";

	private final transient UserData data;
	private final transient TextAnalyzer analyzer = new TextAnalyzer();

	// 介面元件
	private final JTextPane editor = new JTextPane();
	private final JComboBox<Mode> modeBox = new JComboBox<>(Mode.values());
	private final JRadioButton stepView = new JRadioButton("邊看邊分析", true);
	private final JRadioButton scanView = new JRadioButton("一次掃描");
	private final JLabel statusLabel = new JLabel();
	private final JLabel paragraphLabel = new JLabel();
	private final DefaultListModel<Issue> issueModel = new DefaultListModel<>();
	private final JList<Issue> issueList = new JList<>(issueModel);
	private final JLabel questionPreview = new JLabel(" ");
	private final JTextArea questionArea = new JTextArea();
	private final JTabbedPane tabs = new JTabbedPane();
	private final DefaultTableModel unknownModel = new DefaultTableModel(new String[] { "日期", "詞", "出處" }, 0) {
		private static final long serialVersionUID = 1L;

		@Override
		public boolean isCellEditable(int row, int column) {
			return false;
		}
	};
	private final JTable unknownTable = new JTable(unknownModel);
	private final DefaultTreeModel knownTreeModel = new DefaultTreeModel(new DefaultMutableTreeNode());
	private final JTree knownTree = new JTree(knownTreeModel);
	private final JComboBox<TermFolders.By> knownBy = new JComboBox<>(TermFolders.By.values()); // 預設依日期
	private final JTextField knownFilter = new JTextField(10);
	/** 使用者收合的資料夾，重新整理後維持收合 */
	private final transient Set<String> collapsedFolders = new HashSet<>();
	private final JTextArea historyArea = new JTextArea();

	// 狀態
	private final transient Map<String, Decision> decisions = new HashMap<>();
	private final transient List<Issue> manualMarks = new ArrayList<>();
	private transient List<Issue> issues = List.of();
	private transient List<Span> paragraphs = List.of();
	private int currentParagraph;
	private int score = 100;
	private boolean restyling;
	private boolean movingCaret;
	private boolean updatingQuestions;
	private boolean questionEdited;
	private boolean pendingHistory;
	private String lastHistoryText = "";
	private final Timer reanalyzeTimer = new Timer(600, e -> analyze(pendingHistory));

	public MainWindow(UserData data) {
		super("思緒釐清器 ThinkClear");
		this.data = data;
		reanalyzeTimer.setRepeats(false);
		setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		buildUi();
		installKeys();
		refreshUnknownTab();
		refreshKnownTab();
		refreshHistoryTab();
		setSize(1280, 800);
		setLocationRelativeTo(null);
	}

	// ================================================================== 介面

	private void buildUi() {
		Font uiFont = new Font(FONT, Font.PLAIN, 14);

		// 上方工具列
		JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
		toolbar.add(label("內容：", uiFont));
		modeBox.setFont(uiFont);
		modeBox.addActionListener(e -> analyze(false));
		toolbar.add(modeBox);
		toolbar.add(label("　讀法：", uiFont));
		ButtonGroup group = new ButtonGroup();
		for (JRadioButton b : new JRadioButton[] { stepView, scanView }) {
			b.setFont(uiFont);
			group.add(b);
			b.addActionListener(e -> refreshView());
			toolbar.add(b);
		}
		toolbar.add(button("↑ 上一段", uiFont, e -> moveParagraph(-1), "Ctrl+↑"));
		toolbar.add(button("↓ 下一段", uiFont, e -> moveParagraph(1), "Ctrl+↓"));
		toolbar.add(button("不懂（選取的文字）", uiFont, e -> markSelection(), "Ctrl+D：把選取的文字（沒選取就是游標所在的那一句）標成不懂"));
		toolbar.add(button("重新分析", uiFont, e -> analyze(true), "Ctrl+Enter"));
		toolbar.add(button("清除", uiFont, e -> clearAll(), "清空文字與這次的標記（詞庫與生詞本不受影響）"));

		JPanel statusBar = new JPanel(new BorderLayout());
		statusBar.setBorder(BorderFactory.createEmptyBorder(2, 12, 4, 12));
		statusLabel.setFont(new Font(FONT, Font.BOLD, 14));
		paragraphLabel.setFont(uiFont);
		statusBar.add(statusLabel, BorderLayout.WEST);
		statusBar.add(paragraphLabel, BorderLayout.EAST);

		JPanel north = new JPanel(new BorderLayout());
		north.add(toolbar, BorderLayout.NORTH);
		north.add(statusBar, BorderLayout.SOUTH);

		// 左邊：文字
		editor.setFont(new Font(FONT, Font.PLAIN, 16));
		editor.setMargin(new Insets(14, 18, 14, 18));
		editor.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				if (e.getLength() > 40) {
					pendingHistory = true; // 貼上一大段文字：分析完記一筆紀錄
				}
				textChanged();
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				textChanged();
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
				// 只是顏色改變，不用重新分析
			}
		});
		editor.addCaretListener(e -> caretMoved(e.getDot()));
		JScrollPane editorScroll = new JScrollPane(editor);
		editorScroll.setBorder(BorderFactory.createTitledBorder("把要讀的文字貼在這裡"));

		// 右邊：分頁
		tabs.setFont(uiFont);
		tabs.addTab("提示", buildIssueTab(uiFont));
		tabs.addTab("追問清單", buildQuestionTab(uiFont));
		tabs.addTab("生詞本", buildUnknownTab(uiFont));
		tabs.addTab("我的詞庫", buildKnownTab(uiFont));
		tabs.addTab("紀錄", buildHistoryTab(uiFont));

		JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, editorScroll, tabs);
		split.setResizeWeight(0.62);
		split.setDividerLocation(760);

		getContentPane().setLayout(new BorderLayout());
		getContentPane().add(north, BorderLayout.NORTH);
		getContentPane().add(split, BorderLayout.CENTER);
	}

	private JComponent buildIssueTab(Font uiFont) {
		issueList.setFont(new Font(FONT, Font.PLAIN, 14));
		issueList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		issueList.setCellRenderer(new IssueRenderer());
		issueList.addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				Issue is = issueList.getSelectedValue();
				questionPreview.setText(is == null ? " " : "<html><b>追問：</b>" + html(is.question()) + "</html>");
				jumpTo(is);
			}
		});

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		buttons.add(button("我懂", uiFont, e -> decide(Decision.KNOWN), "術語會加進「我的詞庫」，之後不再標出來（快捷鍵 K）"));
		buttons.add(button("不懂", uiFont, e -> decide(Decision.UNKNOWN), "加進追問清單；術語也會記進生詞本（快捷鍵 U）"));
		buttons.add(button("取消判斷", uiFont, e -> decide(Decision.UNDECIDED), null));
		issueList.getInputMap().put(KeyStroke.getKeyStroke('k'), "known");
		issueList.getInputMap().put(KeyStroke.getKeyStroke('u'), "unknown");
		issueList.getActionMap().put("known", action(e -> decide(Decision.KNOWN)));
		issueList.getActionMap().put("unknown", action(e -> decide(Decision.UNKNOWN)));

		questionPreview.setFont(uiFont);
		questionPreview.setBorder(BorderFactory.createEmptyBorder(4, 8, 6, 8));
		questionPreview.setPreferredSize(new Dimension(300, 52));
		questionPreview.setVerticalAlignment(JLabel.TOP);

		JPanel south = new JPanel(new BorderLayout());
		south.add(questionPreview, BorderLayout.CENTER);
		south.add(buttons, BorderLayout.SOUTH);

		JPanel panel = new JPanel(new BorderLayout());
		panel.add(new JScrollPane(issueList), BorderLayout.CENTER);
		panel.add(south, BorderLayout.SOUTH);
		return panel;
	}

	private JComponent buildQuestionTab(Font uiFont) {
		questionArea.setFont(new Font(FONT, Font.PLAIN, 15));
		questionArea.setLineWrap(true);
		questionArea.setWrapStyleWord(false);
		questionArea.setMargin(new Insets(10, 10, 10, 10));
		questionArea.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				edited();
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				edited();
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
			}

			private void edited() {
				if (!updatingQuestions) {
					questionEdited = true; // 使用者自己改過，就不再自動覆蓋
				}
			}
		});
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		buttons.add(button("複製", uiFont, e -> copyQuestions(), "複製到剪貼簿，直接貼給 AI"));
		buttons.add(button("重新產生", uiFont, e -> {
			questionEdited = false;
			refreshQuestions();
		}, "捨棄手動修改，依照目前的「不懂」重新產生"));
		JPanel panel = new JPanel(new BorderLayout());
		panel.add(new JScrollPane(questionArea), BorderLayout.CENTER);
		panel.add(buttons, BorderLayout.SOUTH);
		return panel;
	}

	private JComponent buildUnknownTab(Font uiFont) {
		unknownTable.setFont(uiFont);
		unknownTable.setRowHeight(24);
		unknownTable.getTableHeader().setFont(uiFont);
		unknownTable.getColumnModel().getColumn(0).setPreferredWidth(110);
		unknownTable.getColumnModel().getColumn(1).setPreferredWidth(110);
		unknownTable.getColumnModel().getColumn(2).setPreferredWidth(300);
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		buttons.add(button("我懂了，移到詞庫", uiFont, e -> {
			int row = unknownTable.getSelectedRow();
			if (row >= 0) {
				data.addKnown((String) unknownModel.getValueAt(row, 1));
				afterDataChanged();
			}
		}, null));
		JPanel panel = new JPanel(new BorderLayout());
		panel.add(new JScrollPane(unknownTable), BorderLayout.CENTER);
		panel.add(buttons, BorderLayout.SOUTH);
		return panel;
	}

	/**
	 * 我的詞庫：像檔案總管一樣，把詞分到資料夾裡管理（預設依加入日期）。
	 * 可以多選；資料夾選起來就是選裡面所有的詞。Delete 刪除、F2 重新命名。
	 */
	private JComponent buildKnownTab(Font uiFont) {
		knownTree.setFont(uiFont);
		knownTree.setRootVisible(false);
		knownTree.setShowsRootHandles(true);
		knownTree.setRowHeight(24);
		knownTree.getSelectionModel().setSelectionMode(TreeSelectionModel.DISCONTIGUOUS_TREE_SELECTION);
		knownTree.setCellRenderer(new TermRenderer());
		knownTree.setToolTipText("可以多選（Ctrl／Shift）；選資料夾等於選裡面所有的詞。Delete 刪除、F2 重新命名");
		knownTree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "deleteTerms");
		knownTree.getActionMap().put("deleteTerms", action(e -> deleteSelectedTerms()));
		knownTree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0), "renameTerm");
		knownTree.getActionMap().put("renameTerm", action(e -> renameSelectedTerm()));
		knownTree.addTreeExpansionListener(new TreeExpansionListener() {
			@Override
			public void treeExpanded(TreeExpansionEvent e) {
				collapsedFolders.remove(folderName(e.getPath()));
			}

			@Override
			public void treeCollapsed(TreeExpansionEvent e) {
				collapsedFolders.add(folderName(e.getPath()));
			}
		});

		// 上方：管理方式、搜尋
		knownBy.setFont(uiFont);
		knownBy.addActionListener(e -> refreshKnownTab());
		knownFilter.setFont(uiFont);
		knownFilter.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				refreshKnownTab();
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				refreshKnownTab();
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
				// 純文字欄位不會發生
			}
		});
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		top.add(label("管理方式", uiFont));
		top.add(knownBy);
		top.add(label("　搜尋", uiFont));
		top.add(knownFilter);

		// 下方：新增、重新命名、刪除、匯入、匯出
		JTextField input = new JTextField(12);
		input.setFont(uiFont);
		Runnable add = () -> {
			if (!input.getText().isBlank()) {
				data.addKnown(input.getText());
				input.setText("");
				afterDataChanged();
			}
		};
		input.addActionListener(e -> add.run());
		JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
		row1.add(input);
		row1.add(button("新增", uiFont, e -> add.run(), null));
		row1.add(button("重新命名", uiFont, e -> renameSelectedTerm(), "F2"));
		row1.add(button("刪除", uiFont, e -> deleteSelectedTerms(), "Delete：刪除後，這些詞又會被標出來"));
		JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
		row2.add(button("匯入…", uiFont, e -> importTerms(), "從 .csv 或 .txt（一行一個詞）加入詞庫，已經有的詞會略過"));
		row2.add(button("匯出…", uiFont, e -> exportTerms(), "存成 .csv（加入日期、詞），可以備份或用 Excel 開啟"));
		JPanel bottom = new JPanel(new java.awt.GridLayout(2, 1));
		bottom.add(row1);
		bottom.add(row2);

		JPanel panel = new JPanel(new BorderLayout());
		panel.add(top, BorderLayout.NORTH);
		panel.add(new JScrollPane(knownTree), BorderLayout.CENTER);
		panel.add(bottom, BorderLayout.SOUTH);
		return panel;
	}

	/** 詞庫樹的顯示：資料夾顯示名稱與數量，詞旁邊用灰字標出加入時間 */
	private final class TermRenderer extends DefaultTreeCellRenderer {
		private static final long serialVersionUID = 1L;

		@Override
		public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded,
				boolean leaf, int row, boolean hasFocus) {
			super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
			Object o = ((DefaultMutableTreeNode) value).getUserObject();
			if (o instanceof TermFolders.Folder f) {
				setText("<html>" + escapeHtml(f.name()) + "　<font color='#8a8a8a'>" + f.terms().size() + " 個</font></html>");
			} else if (o instanceof UserData.KnownTerm k) {
				String d = k.date();
				// 依日期時資料夾已經是日期，只顯示時間；其他方式顯示日期
				String when = knownBy.getSelectedItem() == TermFolders.By.DATE
						? (d.length() > 11 ? d.substring(11) : "")
						: TermFolders.day(k);
				setText(when.isEmpty() ? k.term()
						: "<html>" + escapeHtml(k.term()) + "　<font color='#8a8a8a'>" + when + "</font></html>");
			}
			return this;
		}
	}

	private static String escapeHtml(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String folderName(TreePath path) {
		Object o = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
		return o instanceof TermFolders.Folder f ? f.name() : "";
	}

	/** 選取的詞；選到資料夾就算裡面所有的詞 */
	private List<UserData.KnownTerm> selectedTerms() {
		Set<UserData.KnownTerm> out = new LinkedHashSet<>();
		TreePath[] paths = knownTree.getSelectionPaths();
		if (paths != null) {
			for (TreePath p : paths) {
				Object o = ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
				if (o instanceof TermFolders.Folder f) {
					out.addAll(f.terms());
				} else if (o instanceof UserData.KnownTerm k) {
					out.add(k);
				}
			}
		}
		return new ArrayList<>(out);
	}

	private void deleteSelectedTerms() {
		List<UserData.KnownTerm> sel = selectedTerms();
		if (sel.isEmpty()) {
			JOptionPane.showMessageDialog(this, "請先選取要刪除的詞或資料夾。");
			return;
		}
		String what = sel.size() == 1 ? "「" + sel.get(0).term() + "」" : " " + sel.size() + " 個詞";
		int ok = JOptionPane.showConfirmDialog(this, "要從詞庫刪除" + what + "嗎？\n刪除後，這些詞又會被標出來。", "刪除",
				JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		if (ok == JOptionPane.YES_OPTION) {
			data.removeKnown(sel.stream().map(UserData.KnownTerm::term).toList());
			afterDataChanged();
		}
	}

	private void renameSelectedTerm() {
		TreePath p = knownTree.getSelectionPath();
		Object o = p == null ? null : ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
		if (!(o instanceof UserData.KnownTerm k) || knownTree.getSelectionCount() != 1) {
			JOptionPane.showMessageDialog(this, "請先選取一個詞（不是資料夾）。");
			return;
		}
		Object input = JOptionPane.showInputDialog(this, "新的名稱：", "重新命名", JOptionPane.PLAIN_MESSAGE, null, null,
				k.term());
		if (input == null || input.toString().strip().equals(k.term())) {
			return;
		}
		if (data.renameKnown(k.term(), input.toString())) {
			afterDataChanged();
			selectKnownTerm(Issue.normalizeTerm(input.toString())); // 改名後仍然選取它
		} else {
			JOptionPane.showMessageDialog(this,
					input.toString().isBlank() ? "名稱不能是空的。" : "「" + input.toString().strip() + "」已經在詞庫裡了。");
		}
	}

	/** 在詞庫樹裡選取某個詞並捲到看得見的位置 */
	private void selectKnownTerm(String key) {
		for (int r = 0; r < knownTree.getRowCount(); r++) {
			TreePath p = knownTree.getPathForRow(r);
			if (((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject() instanceof UserData.KnownTerm k
					&& k.key().equals(key)) {
				knownTree.setSelectionPath(p);
				knownTree.scrollPathToVisible(p);
				return;
			}
		}
	}

	private void importTerms() {
		JFileChooser chooser = new JFileChooser();
		chooser.setDialogTitle("匯入詞庫");
		chooser.setFileFilter(new FileNameExtensionFilter("詞庫檔（*.csv、*.txt）", "csv", "txt"));
		if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
			return;
		}
		try {
			List<UserData.KnownTerm> list = UserData.readTermFile(chooser.getSelectedFile().toPath());
			int added = data.importKnown(list);
			afterDataChanged();
			JOptionPane.showMessageDialog(this, "加入 " + added + " 個新詞"
					+ (list.size() > added ? "（" + (list.size() - added) + " 個已經在詞庫裡，略過）" : "") + "。");
		} catch (java.nio.charset.CharacterCodingException e) {
			JOptionPane.showMessageDialog(this, "這個檔案不是 UTF-8 編碼。\n請用記事本開啟，「另存新檔」時把編碼選成 UTF-8，再匯入一次。",
					"匯入失敗", JOptionPane.ERROR_MESSAGE);
		} catch (IOException | UncheckedIOException e) {
			JOptionPane.showMessageDialog(this, "讀不到這個檔案：\n" + e.getMessage(), "匯入失敗", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void exportTerms() {
		JFileChooser chooser = new JFileChooser();
		chooser.setDialogTitle("匯出詞庫");
		chooser.setFileFilter(new FileNameExtensionFilter("CSV（*.csv）", "csv"));
		chooser.setSelectedFile(new File("我的詞庫_" + LocalDate.now() + ".csv"));
		if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
			return;
		}
		File f = chooser.getSelectedFile();
		if (!f.getName().toLowerCase().endsWith(".csv")) {
			f = new File(f.getParentFile(), f.getName() + ".csv");
		}
		if (f.exists() && JOptionPane.showConfirmDialog(this, f.getName() + " 已經存在，要覆蓋嗎？", "匯出",
				JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
			return;
		}
		try {
			data.exportKnown(f.toPath());
			JOptionPane.showMessageDialog(this, "已匯出 " + data.knownEntries().size() + " 個詞到\n" + f);
		} catch (UncheckedIOException e) {
			JOptionPane.showMessageDialog(this, "存檔失敗：\n" + e.getMessage(), "匯出失敗", JOptionPane.ERROR_MESSAGE);
		}
	}

	private JComponent buildHistoryTab(Font uiFont) {
		historyArea.setFont(uiFont);
		historyArea.setEditable(false);
		historyArea.setMargin(new Insets(8, 8, 8, 8));
		return new JScrollPane(historyArea);
	}

	private void installKeys() {
		JComponent root = getRootPane();
		bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK), "mark", e -> markSelection());
		bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_UP, InputEvent.CTRL_DOWN_MASK), "prev", e -> moveParagraph(-1));
		bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, InputEvent.CTRL_DOWN_MASK), "next", e -> moveParagraph(1));
		bind(root, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "analyze", e -> analyze(true));
		// 文字框本身的 Ctrl+↑↓ 預設是移動游標，改成切換段落
		editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, InputEvent.CTRL_DOWN_MASK), "prev");
		editor.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, InputEvent.CTRL_DOWN_MASK), "next");
		editor.getActionMap().put("prev", action(e -> moveParagraph(-1)));
		editor.getActionMap().put("next", action(e -> moveParagraph(1)));
	}

	// ================================================================== 分析

	public String text() {
		try {
			// 不用 getText()：它會把換行轉成 \r\n，位置就對不上了
			return editor.getDocument().getText(0, editor.getDocument().getLength());
		} catch (BadLocationException e) {
			throw new IllegalStateException(e);
		}
	}

	public void setText(String text) {
		setText(text, true);
	}

	/** @param recordHistory 是否記進紀錄（開啟時的範例文字不記） */
	public void setText(String text, boolean recordHistory) {
		editor.setText(text.replace("\r\n", "\n"));
		editor.setCaretPosition(0);
		currentParagraph = 0;
		analyze(recordHistory);
	}

	private void textChanged() {
		if (!restyling) {
			reanalyzeTimer.restart(); // 停止打字 0.6 秒後才重新分析
		}
	}

	/** 重新分析整篇，並保留使用者先前的判斷。 */
	public void analyze(boolean recordHistory) {
		reanalyzeTimer.stop();
		pendingHistory = false;
		String text = text();
		Mode mode = (Mode) modeBox.getSelectedItem();
		List<Issue> found = new ArrayList<>(analyzer.analyze(text, mode, data.knownTerms()));
		score = TextAnalyzer.clarityScore(found, text);

		// 手動標記：文字改過後，重新找出它們的位置
		List<Issue> relocated = new ArrayList<>();
		for (Issue m : manualMarks) {
			int at = text.indexOf(m.text());
			if (at >= 0) {
				relocated.add(new Issue(IssueType.MANUAL, at, at + m.text().length(), m.text(), m.context()));
			}
		}
		manualMarks.clear();
		manualMarks.addAll(relocated);
		found.addAll(relocated);
		found.sort((a, b) -> a.start() != b.start() ? Integer.compare(a.start(), b.start())
				: Integer.compare(a.end(), b.end()));
		issues = found;

		paragraphs = TextAnalyzer.paragraphs(text);
		currentParagraph = Math.max(0, Math.min(currentParagraph, paragraphs.size() - 1));

		if (recordHistory && !text.isBlank() && !text.equals(lastHistoryText)) {
			lastHistoryText = text;
			data.appendHistory(mode, countChars(text), score, issues.size() - manualMarks.size());
			refreshHistoryTab();
		}
		refreshView();
		refreshQuestions();
	}

	private static int countChars(String s) {
		int n = 0;
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isWhitespace(s.charAt(i))) {
				n++;
			}
		}
		return n;
	}

	private boolean stepMode() {
		return stepView.isSelected();
	}

	private Span currentSpan() {
		return paragraphs.isEmpty() ? null : paragraphs.get(currentParagraph);
	}

	private boolean inCurrentParagraph(Issue is) {
		Span p = currentSpan();
		return p != null && is.start() < p.end() && is.end() > p.start();
	}

	public Decision decisionOf(Issue is) {
		return decisions.getOrDefault(is.key(), Decision.UNDECIDED);
	}

	// ================================================================== 畫面更新

	/** 依照目前的讀法重畫：文字顏色、底色標示、提示清單、狀態列。 */
	private void refreshView() {
		refreshStyles();
		refreshHighlights(issueList.getSelectedValue());
		refreshList();
		refreshStatus();
	}

	/** 邊看邊分析：目前這一段是黑字，其他段落變淡。 */
	private void refreshStyles() {
		restyling = true;
		try {
			StyledDocument doc = editor.getStyledDocument();
			SimpleAttributeSet normal = new SimpleAttributeSet();
			StyleConstants.setForeground(normal, new Color(30, 30, 36));
			doc.setCharacterAttributes(0, doc.getLength(), normal, false);
			Span p = currentSpan();
			if (stepMode() && p != null) {
				SimpleAttributeSet dim = new SimpleAttributeSet();
				StyleConstants.setForeground(dim, new Color(175, 175, 185));
				doc.setCharacterAttributes(0, p.start(), dim, false);
				doc.setCharacterAttributes(p.end(), doc.getLength() - p.end(), dim, false);
			}
		} finally {
			restyling = false;
		}
	}

	private void refreshHighlights(Issue selected) {
		Highlighter h = editor.getHighlighter();
		h.removeAllHighlights();
		try {
			Span p = currentSpan();
			if (stepMode() && p != null) {
				h.addHighlight(p.start(), p.end(), Painters.PARAGRAPH);
			}
			for (Issue is : issues) {
				Decision d = decisionOf(is);
				if (d == Decision.KNOWN) {
					continue;
				}
				Highlighter.HighlightPainter painter;
				if (d == Decision.UNKNOWN) {
					painter = Painters.UNKNOWN;
				} else {
					// 邊看邊分析時，其他段落的提示畫得更淡
					int alpha = stepMode() && !inCurrentParagraph(is) ? 60 : 200;
					painter = Painters.hint(is.type().color, alpha);
				}
				h.addHighlight(is.start(), is.end(), painter);
			}
			if (selected != null) {
				h.addHighlight(selected.start(), selected.end(), Painters.SELECTED);
			}
		} catch (BadLocationException e) {
			// 文字剛被修改、還沒重新分析：等計時器重新分析即可
		}
		editor.repaint();
	}

	private void refreshList() {
		Issue keep = issueList.getSelectedValue();
		issueModel.clear();
		for (Issue is : issues) {
			if (!stepMode() || inCurrentParagraph(is)) {
				issueModel.addElement(is);
			}
		}
		if (keep != null) {
			issueList.setSelectedValue(keep, false);
		}
	}

	private void refreshStatus() {
		long unknown = issues.stream().filter(i -> decisionOf(i) == Decision.UNKNOWN).count();
		long auto = issues.stream().filter(i -> i.type() != IssueType.MANUAL).count();
		statusLabel.setText(String.format("清晰度 %d 分　｜　提示 %d 個　｜　不懂 %d 個", score, auto, unknown));
		statusLabel.setForeground(score >= 80 ? new Color(30, 130, 60) : score >= 60 ? new Color(190, 120, 0)
				: new Color(200, 50, 40));
		if (stepMode() && !paragraphs.isEmpty()) {
			long here = issues.stream().filter(this::inCurrentParagraph).count();
			long undecided = issues.stream()
					.filter(i -> inCurrentParagraph(i) && decisionOf(i) == Decision.UNDECIDED).count();
			paragraphLabel.setText(String.format("第 %d / %d 段　（本段提示 %d 個，還沒判斷 %d 個）", currentParagraph + 1,
					paragraphs.size(), here, undecided));
		} else {
			paragraphLabel.setText(paragraphs.isEmpty() ? "" : "共 " + paragraphs.size() + " 段");
		}
	}

	private void refreshQuestions() {
		if (questionEdited) {
			return;
		}
		List<Issue> unknown = new ArrayList<>();
		for (Issue is : issues) {
			if (decisionOf(is) == Decision.UNKNOWN) {
				unknown.add(is);
			}
		}
		updatingQuestions = true;
		String q = QuestionBuilder.build(unknown, (Mode) modeBox.getSelectedItem());
		questionArea.setText(q.isEmpty() ? "" : q);
		updatingQuestions = false;
		tabs.setTitleAt(1, unknown.isEmpty() ? "追問清單" : "追問清單（" + unknown.size() + "）");
	}

	private void refreshUnknownTab() {
		unknownModel.setRowCount(0);
		List<UserData.UnknownTerm> list = data.unknownTerms();
		for (int i = list.size() - 1; i >= 0; i--) { // 新的在上面
			UserData.UnknownTerm u = list.get(i);
			unknownModel.addRow(new Object[] { u.date(), u.term(), u.context() });
		}
		tabs.setTitleAt(2, "生詞本（" + list.size() + "）");
	}

	private void refreshKnownTab() {
		// 記住選取的詞，重建之後再選回來
		Set<String> selected = new HashSet<>();
		for (UserData.KnownTerm k : selectedTerms()) {
			selected.add(k.key());
		}
		Set<String> keepCollapsed = new HashSet<>(collapsedFolders); // 重建時的展開事件會改到 collapsedFolders
		DefaultMutableTreeNode root = new DefaultMutableTreeNode();
		List<TermFolders.Folder> folders = TermFolders.group(data.knownEntries(),
				(TermFolders.By) knownBy.getSelectedItem(), knownFilter.getText(), LocalDate.now());
		for (TermFolders.Folder f : folders) {
			DefaultMutableTreeNode folder = new DefaultMutableTreeNode(f);
			for (UserData.KnownTerm k : f.terms()) {
				folder.add(new DefaultMutableTreeNode(k, false));
			}
			root.add(folder);
		}
		knownTreeModel.setRoot(root);
		List<TreePath> reselect = new ArrayList<>();
		for (int i = 0; i < root.getChildCount(); i++) {
			DefaultMutableTreeNode folder = (DefaultMutableTreeNode) root.getChildAt(i);
			TreePath path = new TreePath(new Object[] { root, folder });
			if (!keepCollapsed.contains(((TermFolders.Folder) folder.getUserObject()).name())) {
				knownTree.expandPath(path);
			}
			for (int j = 0; j < folder.getChildCount(); j++) {
				DefaultMutableTreeNode leaf = (DefaultMutableTreeNode) folder.getChildAt(j);
				if (selected.contains(((UserData.KnownTerm) leaf.getUserObject()).key())) {
					reselect.add(path.pathByAddingChild(leaf));
				}
			}
		}
		collapsedFolders.clear();
		collapsedFolders.addAll(keepCollapsed);
		knownTree.setSelectionPaths(reselect.toArray(new TreePath[0]));
		tabs.setTitleAt(3, "我的詞庫（" + data.knownEntries().size() + "）");
	}

	private void refreshHistoryTab() {
		StringBuilder sb = new StringBuilder();
		List<String> lines = data.historyLines();
		if (lines.isEmpty()) {
			sb.append("還沒有紀錄。每次貼上新的文字分析後，這裡會記下日期、字數、清晰度和提示數。");
		}
		for (String line : lines) {
			sb.append(String.join("　", Csv.parseLine(line))).append('\n');
		}
		historyArea.setText(sb.toString());
	}

	// ================================================================== 動作

	/** 對右邊選到的提示做判斷，然後自動跳到下一個還沒判斷的。 */
	private void decide(Decision d) {
		Issue is = issueList.getSelectedValue();
		if (is == null) {
			return;
		}
		int index = issueList.getSelectedIndex();
		if (d == Decision.KNOWN && is.type() == IssueType.TERM) {
			data.addKnown(is.text()); // 術語：記進詞庫，重新分析後就不會再出現
			decisions.remove(is.key());
			afterDataChanged();
		} else if (d == Decision.KNOWN && is.type() == IssueType.MANUAL) {
			manualMarks.removeIf(m -> m.text().equals(is.text()));
			decisions.remove(is.key());
			analyze(false);
		} else {
			if (d == Decision.UNDECIDED) {
				decisions.remove(is.key());
			} else {
				decisions.put(is.key(), d);
			}
			if (d == Decision.UNKNOWN && is.type() == IssueType.TERM) {
				data.addUnknown(is.text(), is.context());
				refreshUnknownTab();
			}
			refreshView();
			refreshQuestions();
		}
		selectNextUndecided(index);
	}

	private void selectNextUndecided(int from) {
		for (int i = 0; i < issueModel.size(); i++) {
			int idx = (Math.max(0, from) + i) % issueModel.size();
			if (decisionOf(issueModel.get(idx)) == Decision.UNDECIDED) {
				issueList.setSelectedIndex(idx);
				issueList.ensureIndexIsVisible(idx);
				return;
			}
		}
		issueList.clearSelection();
	}

	/** Ctrl+D：把選取的文字標成「不懂」；沒有選取就標游標所在的那一句。 */
	public void markSelection() {
		String text = text();
		int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
		Span sentence = TextAnalyzer.containing(TextAnalyzer.sentences(text), Math.min(s, Math.max(0, text.length() - 1)));
		if (s == e) {
			if (sentence == null) {
				return;
			}
			s = sentence.start();
			e = sentence.end();
		}
		String marked = text.substring(s, e).strip();
		if (marked.isEmpty()) {
			return;
		}
		int at = text.indexOf(marked, s);
		Issue manual = new Issue(IssueType.MANUAL, at, at + marked.length(), marked,
				sentence == null ? marked : sentence.of(text));
		manualMarks.removeIf(m -> m.text().equals(marked));
		manualMarks.add(manual);
		decisions.put(manual.key(), Decision.UNKNOWN);
		analyze(false);
		tabs.setSelectedIndex(0);
		issueList.setSelectedValue(manual, true);
	}

	private void moveParagraph(int delta) {
		if (paragraphs.isEmpty()) {
			return;
		}
		if (!stepMode()) {
			stepView.setSelected(true);
		}
		currentParagraph = Math.max(0, Math.min(paragraphs.size() - 1, currentParagraph + delta));
		movingCaret = true;
		editor.setCaretPosition(paragraphs.get(currentParagraph).start());
		movingCaret = false;
		scrollToParagraph();
		issueList.clearSelection();
		refreshView();
		selectNextUndecided(0);
	}

	private void scrollToParagraph() {
		Span p = currentSpan();
		if (p == null) {
			return;
		}
		try {
			Rectangle2D a = editor.modelToView2D(p.start());
			Rectangle2D b = editor.modelToView2D(p.end());
			if (a != null && b != null) {
				editor.scrollRectToVisible(new Rectangle(0, (int) a.getY() - 30, 10,
						(int) (b.getMaxY() - a.getY()) + 60));
			}
		} catch (BadLocationException e) {
			// 忽略
		}
	}

	/** 邊看邊分析時，點到別的段落就切換過去。 */
	private void caretMoved(int dot) {
		if (movingCaret || restyling || !stepMode() || paragraphs.isEmpty()) {
			return;
		}
		for (int i = 0; i < paragraphs.size(); i++) {
			Span p = paragraphs.get(i);
			if (dot >= p.start() && dot <= p.end() && i != currentParagraph) {
				currentParagraph = i;
				SwingUtilities.invokeLater(this::refreshView);
				return;
			}
		}
	}

	private void jumpTo(Issue is) {
		refreshHighlights(is);
		if (is == null) {
			return;
		}
		try {
			Rectangle2D r = editor.modelToView2D(is.start());
			if (r != null) {
				editor.scrollRectToVisible(new Rectangle((int) r.getX(), (int) r.getY() - 40, 10, 120));
			}
		} catch (BadLocationException e) {
			// 忽略
		}
	}

	private void copyQuestions() {
		String q = questionArea.getText();
		if (!q.isBlank()) {
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(q), null);
			questionPreview.setText("已複製追問清單，可以直接貼給 AI。");
		}
	}

	private void clearAll() {
		manualMarks.clear();
		decisions.clear();
		questionEdited = false;
		editor.setText("");
		analyze(false);
	}

	/** 詞庫或生詞本變了：更新分頁並重新分析（詞庫裡的術語不再被標出來）。 */
	private void afterDataChanged() {
		refreshUnknownTab();
		refreshKnownTab();
		analyze(false);
	}

	// ================================================================== 測試用（截圖）

	public void setMode(Mode mode) {
		modeBox.setSelectedItem(mode);
	}

	public void setStepView(boolean step) {
		(step ? stepView : scanView).setSelected(true);
		refreshView();
	}

	public void goToParagraph(int index) {
		currentParagraph = 0;
		moveParagraph(index);
	}

	public List<Issue> currentIssues() {
		return issues;
	}

	public void selectIssue(Issue is) {
		issueList.setSelectedValue(is, true);
	}

	public void decideSelected(Decision d) {
		decide(d);
	}

	public void selectText(int start, int end) {
		editor.select(start, end);
	}

	public void showTab(int index) {
		tabs.setSelectedIndex(index);
	}

	public void setKnownView(TermFolders.By by, String filter) {
		knownBy.setSelectedItem(by);
		knownFilter.setText(filter);
		refreshKnownTab();
	}

	// ================================================================== 小工具

	private static JLabel label(String text, Font f) {
		JLabel l = new JLabel(text);
		l.setFont(f);
		return l;
	}

	private static JButton button(String text, Font f, java.awt.event.ActionListener al, String tip) {
		JButton b = new JButton(text);
		b.setFont(f);
		b.addActionListener(al);
		b.setFocusable(false); // 按按鈕不會搶走文字框的游標與選取範圍
		if (tip != null) {
			b.setToolTipText(tip);
		}
		return b;
	}

	private static AbstractAction action(java.awt.event.ActionListener al) {
		return new AbstractAction() {
			private static final long serialVersionUID = 1L;

			@Override
			public void actionPerformed(ActionEvent e) {
				al.actionPerformed(e);
			}
		};
	}

	private static void bind(JComponent c, KeyStroke ks, String name, java.awt.event.ActionListener al) {
		c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, name);
		c.getActionMap().put(name, action(al));
	}

	static String html(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** 提示清單的每一列：彩色的種類標籤 + 內容 + 判斷結果。 */
	private class IssueRenderer extends DefaultListCellRenderer {
		private static final long serialVersionUID = 1L;

		@Override
		public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
				boolean focus) {
			super.getListCellRendererComponent(list, value, index, selected, focus);
			Issue is = (Issue) value;
			Color c = is.type().color;
			String hex = String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
			Decision d = decisionOf(is);
			String tag = switch (d) {
			case KNOWN -> "　<font color='#2e7d32'>（懂了）</font>";
			case UNKNOWN -> "　<font color='#c62828'><b>【不懂】</b></font>";
			default -> "";
			};
			String body = html(is.preview());
			if (d == Decision.KNOWN) {
				body = "<font color='#999999'>" + body + "</font>";
			}
			setText("<html><span style='background:" + hex + "'>&nbsp;" + is.type().label + "&nbsp;</span>&nbsp; "
					+ body + tag + "</html>");
			setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
			return this;
		}
	}
}
