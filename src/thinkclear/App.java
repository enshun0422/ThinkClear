package thinkclear;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * 程式進入點。
 *
 * <pre>
 * 一般使用：      java -p bin -m ThinkClear/thinkclear.App
 * 命令列分析：    ... --dump 檔案.txt [SELF]          （列出所有提示）
 * 測試截圖：      ... --snapshot 輸出.png 檔案.txt [選項...]
 * </pre>
 */
public class App {

	private static final String SAMPLE = """
			歡迎使用思緒釐清器！把 AI 的回答、講義或自己的想法貼在這裡，右邊會列出可能不清楚的地方。

			邊看邊分析：一次看一段（Ctrl+↓ 下一段），看不懂的地方選取後按 Ctrl+D。右邊的提示按「我懂」或「不懂」，術語按了「我懂」之後就不會再被標出來。

			範例：我們用 Highlighter 上色，再用 modelToView2D 換算座標。公式如下：
			screenX = (col - row) * TILE_W / 2

			顯然只要把深度排序做好就沒問題了。這個做法也適用於 RenderItem。

			讀完後到「追問清單」按「複製」，就能直接貼回去問 AI。
			""";

	public static void main(String[] args) throws Exception {
		if (args.length >= 2 && args[0].equals("--dump")) {
			dump(args);
			return;
		}
		if (args.length >= 3 && args[0].equals("--snapshot")) {
			snapshot(args);
			return;
		}
		SwingUtilities.invokeLater(() -> {
			useSystemLookAndFeel();
			MainWindow w = new MainWindow(new UserData(UserData.defaultDir()));
			w.setText(SAMPLE, false);
			w.setVisible(true);
		});
	}

	private static void useSystemLookAndFeel() {
		try {
			UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
		} catch (Exception e) {
			// 用預設外觀也沒關係
		}
	}

	private static String readText(String file) throws IOException {
		return Files.readString(Path.of(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	/** 命令列：列出所有提示（調整規則時用）。 */
	private static void dump(String[] args) throws IOException {
		String text = readText(args[1]);
		Mode mode = args.length > 2 && args[2].equalsIgnoreCase("SELF") ? Mode.SELF : Mode.READING;
		List<Issue> issues = new TextAnalyzer().analyze(text, mode, new UserData(UserData.defaultDir()).knownTerms());
		for (Issue is : issues) {
			System.out.printf("%-8s %s%n", is.type().label, Issue.snippet(is.text(), 60));
		}
		System.out.printf("%n%d 個提示，清晰度 %d 分（%s）%n", issues.size(), TextAnalyzer.clarityScore(issues, text),
				mode);
	}

	/**
	 * 測試截圖：不顯示視窗，把畫面存成 PNG。資料存在暫存資料夾，不會動到真正的詞庫。
	 * 選項：mode=SELF  view=scan  para=段落編號  unknown=提示編號,提示編號  known=提示編號
	 * select=起點-終點（再加 mark 表示按 Ctrl+D） tab=分頁編號
	 * data=資料夾（改用這個資料夾的詞庫） termsby=DATE|INITIAL|KIND filter=詞庫搜尋
	 */
	private static void snapshot(String[] args) throws Exception {
		Map<String, String> opt = new HashMap<>();
		for (int i = 3; i < args.length; i++) {
			String[] kv = args[i].split("=", 2);
			opt.put(kv[0], kv.length > 1 ? kv[1] : "1");
		}
		String text = readText(args[2]);
		Path dataDir = opt.containsKey("data") ? Path.of(opt.get("data")) : Files.createTempDirectory("thinkclear-snapshot");
		SwingUtilities.invokeAndWait(() -> {
			useSystemLookAndFeel();
			MainWindow w = new MainWindow(new UserData(dataDir));
			if (opt.containsKey("mode")) {
				w.setMode(Mode.valueOf(opt.get("mode")));
			}
			w.setText(text);
			w.setStepView(!"scan".equals(opt.get("view")));
			w.pack();
			w.setSize(1280, 800);
			w.validate();
			if (opt.containsKey("para")) {
				w.goToParagraph(Integer.parseInt(opt.get("para")));
			}
			for (String key : new String[] { "unknown", "known" }) {
				if (opt.containsKey(key)) {
					for (String n : opt.get(key).split(",")) {
						List<Issue> list = w.currentIssues();
						int idx = Integer.parseInt(n);
						if (idx < list.size()) {
							w.selectIssue(list.get(idx));
							w.decideSelected(key.equals("known") ? MainWindow.Decision.KNOWN
									: MainWindow.Decision.UNKNOWN);
						}
					}
				}
			}
			if (opt.containsKey("select")) {
				String[] r = opt.get("select").split("-");
				w.selectText(Integer.parseInt(r[0]), Integer.parseInt(r[1]));
				if (opt.containsKey("mark")) {
					w.markSelection();
				}
			}
			if (opt.containsKey("termsby") || opt.containsKey("filter")) {
				w.setKnownView(TermFolders.By.valueOf(opt.getOrDefault("termsby", "DATE")), opt.getOrDefault("filter", ""));
			}
			if (opt.containsKey("tab")) {
				w.showTab(Integer.parseInt(opt.get("tab")));
			}
			w.validate();
			BufferedImage img = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = img.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			w.getRootPane().printAll(g);
			g.dispose();
			try {
				ImageIO.write(img, "png", new File(args[1]));
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
			System.out.println("snapshot -> " + args[1] + "，提示 " + w.currentIssues().size() + " 個");
			w.dispose();
		});
	}
}
