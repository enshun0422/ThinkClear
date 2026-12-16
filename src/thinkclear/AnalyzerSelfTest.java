package thinkclear;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import thinkclear.TermFolders.By;
import thinkclear.TermFolders.Folder;
import thinkclear.UserData.KnownTerm;

/**
 * 自我測試（JDK 沒有內建 JUnit）：每條規則都有正例（該抓到）和反例（不該誤判）。
 * 執行：java -p bin -m ThinkClear/thinkclear.AnalyzerSelfTest
 */
public class AnalyzerSelfTest {

	private static int passed;
	private static int failed;
	private static final TextAnalyzer A = new TextAnalyzer();

	public static void main(String[] args) throws IOException {
		splitting();
		terms();
		formulas();
		sentenceRules();
		selfRules();
		scoreAndQuestions();
		userData();
		knownFolders();
		System.out.printf("%n結果：通過 %d，失敗 %d%n", passed, failed);
		if (failed > 0) {
			System.exit(1);
		}
	}

	// ------------------------------------------------------------------ 測試案例

	private static void splitting() {
		String t = "第一句。第二句！\n- 清單項目\n\n第二段？";
		check("切成 4 句", TextAnalyzer.sentences(t).size() == 4);
		check("清單符號不算在句子裡", TextAnalyzer.sentences(t).get(2).of(t).equals("清單項目"));
		check("空行切成 2 段", TextAnalyzer.paragraphs(t).size() == 2);
		check("連續標點併成一句", TextAnalyzer.sentences("真的嗎？！好。").size() == 2);
	}

	private static void terms() {
		check("英文術語會被標出", has("我們用 Highlighter 來上色。", Mode.READING, IssueType.TERM, "Highlighter"));
		check("已用全形括號解釋的不標", !hasType("Highlighter（標記器）可以上色。", Mode.READING, IssueType.TERM));
		check("已用「是指」解釋的不標", !hasType("sortKey 是指排序用的編號。", Mode.READING, IssueType.TERM));
		check("詞庫裡的不標", A.analyze("我們用 Highlighter 來上色。", Mode.READING, Set.of("highlighter")).isEmpty());
		check("同一個術語只標一次", count("API 很好用。API 也很快。", Mode.READING, IssueType.TERM) == 1);
		check("中文引號術語", has("這叫做「深度排序」。", Mode.READING, IssueType.TERM, "深度排序"));
		check("太長的引號內容不當術語", !hasType("他說「我們明天一起去吃飯吧」。", Mode.READING, IssueType.TERM));
		check("停用字不標", !hasType("A or B 都可以。", Mode.READING, IssueType.TERM));
		check("一般的引號字詞不當術語", !hasType("按下「複製」或「應該」都可以。", Mode.READING, IssueType.TERM));
		check("粗體強調不當術語", !hasType("**一天做得出來**，沒問題。", Mode.READING, IssueType.TERM));
		check("路徑不拆成術語", !hasType("放在 C:\\Users\\USER\\PCCU 和 %USERPROFILE% 底下。", Mode.READING,
				IssueType.TERM));
		check("檔名是一個詞", has("設定寫在 module-info.java 裡。", Mode.READING, IssueType.TERM, "module-info.java")
				&& count("設定寫在 module-info.java 裡。", Mode.READING, IssueType.TERM) == 1);
		check("純符號不當術語", !hasType("用 `。！？` 切句。", Mode.READING, IssueType.TERM));
		check("自己的想法模式不標術語", !hasType("我想用 Swing 做介面。", Mode.SELF, IssueType.TERM));
	}

	private static void formulas() {
		String f = "座標公式如下：\nscreenX = (col - row) * 32\n說明結束。";
		check("公式行會被標出", hasType(f, Mode.READING, IssueType.FORMULA));
		check("公式裡的變數不再當術語", !hasType(f, Mode.READING, IssueType.TERM));
		String fence = "```\nint a = 1;\nint b = 2;\n```";
		check("程式碼區塊合併成 1 個", count(fence, Mode.READING, IssueType.FORMULA) == 1);
		check("程式碼區塊內不標術語", !hasType(fence, Mode.READING, IssueType.TERM));
		check("一般句子不當公式", !hasType("今天天氣很好，我們去散步。", Mode.READING, IssueType.FORMULA));
		check("表格列不當公式", !hasType("| 類型 | 說明 |\n|------|------|", Mode.READING, IssueType.FORMULA));
	}

	private static void sentenceRules() {
		String longSen = "這是一個非常非常長的句子".repeat(7) + "。";
		check("超過 70 字是長句", hasType(longSen, Mode.READING, IssueType.LONG_SENTENCE));
		check("短句不是長句", !hasType("這句很短。", Mode.READING, IssueType.LONG_SENTENCE));
		check("逗號太多是長句", hasType("先做甲，再做乙，然後丙，最後丁，完成。", Mode.READING, IssueType.LONG_SENTENCE));
		check("邊界：剛好 70 字不是長句", !hasType("字".repeat(69) + "。", Mode.READING, IssueType.LONG_SENTENCE));
		check("邊界：71 字是長句", hasType("字".repeat(70) + "。", Mode.READING, IssueType.LONG_SENTENCE));
		check("邊界：剛好 3 個逗號不是長句", !hasType("甲，乙，丙，丁。", Mode.READING, IssueType.LONG_SENTENCE));
		// 使用者回報：卡方分配的定義被標成長句，因為 Z₁, Z₂, ..., Zₖ 的半形逗號被算進去
		check("公式裡列舉的半形逗號不算，定義不是長句", !hasType(
				"若 Z₁, Z₂, ..., Zₖ 是 k 個互相獨立的標準常態變數，它們的平方和 Z₁² + ... + Zₖ² 服從自由度為 k 的卡方分配（χ²）。",
				Mode.READING, IssueType.LONG_SENTENCE));
		check("英文列舉的半形逗號不算", !hasType("座標 (x, y, z, w) 代表一個點。", Mode.READING, IssueType.LONG_SENTENCE));
		check("中文之間的半形逗號照樣算", hasType("先做甲,再做乙,然後丙,最後丁,完成。", Mode.READING, IssueType.LONG_SENTENCE));
		check("「顯然」是省略步驟", has("這顯然是對的。", Mode.READING, IssueType.LEAP, "顯然"));
		check("「只要…就」是省略步驟", hasType("只要改一下設定就好了。", Mode.READING, IssueType.LEAP));
		check("「難不難」不是省略步驟", !hasType("先看整篇難不難。", Mode.READING, IssueType.LEAP));
		String ref = "這個方法很快。這個方法也很穩。";
		check("段落第一句的「這個」會標", count(ref, Mode.READING, IssueType.VAGUE_REFERENCE) == 1);
		check("自己的想法模式：每句句首都檢查", count(ref, Mode.SELF, IssueType.VAGUE_REFERENCE) == 2);
	}

	private static void selfRules() {
		check("模糊用詞", has("我覺得應該可以。", Mode.SELF, IssueType.VAGUE_WORD, "應該"));
		check("看懂模式不標模糊用詞", !hasType("我覺得應該可以。", Mode.READING, IssueType.VAGUE_WORD));
		check("沒有理由的結論", hasType("所以我要用 Swing。", Mode.SELF, IssueType.NO_REASON));
		check("同一句有理由就不標", !hasType("因為比較簡單，所以我要用 Swing。", Mode.SELF, IssueType.NO_REASON));
		check("前一句有理由也不標", !hasType("因為比較簡單。所以我要用 Swing。", Mode.SELF, IssueType.NO_REASON));
		check("沒回答的問題", hasType("要用哪個函式庫？", Mode.SELF, IssueType.OPEN_QUESTION));
		check("看懂模式不標問句", !hasType("要用哪個函式庫？", Mode.READING, IssueType.OPEN_QUESTION));
	}

	private static void scoreAndQuestions() {
		check("沒有提示是 100 分", TextAnalyzer.clarityScore(List.of(), "很清楚的一句話。") == 100);
		check("錯誤輸入：空字串沒有提示、100 分", A.analyze("", Mode.READING, Set.of()).isEmpty()
				&& TextAnalyzer.clarityScore(List.of(), "") == 100);
		check("錯誤輸入：只有空白與換行，沒有段落", TextAnalyzer.paragraphs("  \n\n \n").isEmpty()
				&& A.analyze("  \n\n \n", Mode.SELF, Set.of()).isEmpty());
		check("錯誤輸入：沒關閉的程式碼區塊仍當作程式碼",
				count("```\nint a = 1;", Mode.READING, IssueType.FORMULA) == 1
						&& !hasType("```\nint a = 1;", Mode.READING, IssueType.TERM));
		check("詞庫比對不分大小寫", A.analyze("我們用 API 來連線。", Mode.READING, Set.of("api")).isEmpty());
		String messy = "顯然 API 和 SDK 還有 JVM 都要用，只要裝好就行，這個很簡單。";
		List<Issue> issues = A.analyze(messy, Mode.READING, Set.of());
		check("提示多的分數比較低", TextAnalyzer.clarityScore(issues, messy) < 70);
		String q = QuestionBuilder.build(issues, Mode.READING);
		check("追問有開頭說明", q.startsWith("我讀了你的回答"));
		check("追問有編號", q.contains("1. ") && q.contains("2. "));
		check("沒有不懂就是空字串", QuestionBuilder.build(List.of(), Mode.READING).isEmpty());
	}

	private static void userData() throws IOException {
		Path dir = Files.createTempDirectory("thinkclear-test");
		UserData d = new UserData(dir);
		d.addUnknown("Highlighter", "我們用 Highlighter, 也就是 \"標記器\" 來上色");
		d.addUnknown("highlighter", "重複的詞");
		check("生詞本同一個詞只記一次", d.unknownTerms().size() == 1);
		d.appendHistory(Mode.READING, 100, 80, 3);
		UserData reload = new UserData(dir);
		check("生詞本重新讀取（含逗號與引號）",
				reload.unknownTerms().size() == 1 && reload.unknownTerms().get(0).context().contains("\"標記器\""));
		reload.addKnown("Highlighter");
		check("懂了就從生詞本移除", reload.unknownTerms().isEmpty());
		UserData again = new UserData(dir);
		check("詞庫有保存", again.knownTerms().contains("highlighter"));
		check("歷史紀錄有標題列加一筆", again.historyLines().size() == 2);
		check("加入詞庫時記下今天的日期",
				again.knownEntries().get(0).date().startsWith(LocalDate.now().toString()));
	}

	/** 詞庫的檔案管理：舊檔轉換、改名、刪除、匯入匯出、分資料夾 */
	private static void knownFolders() throws IOException {
		// 舊版 known_terms.txt 自動轉成有日期欄位的 CSV
		Path old = Files.createTempDirectory("thinkclear-old");
		Files.write(old.resolve("known_terms.txt"), List.of("api", "", "swing"), StandardCharsets.UTF_8);
		UserData migrated = new UserData(old);
		check("舊版詞庫轉換：詞都在、日期留空",
				migrated.knownEntries().size() == 2 && migrated.knownEntries().get(0).date().isEmpty());
		check("舊版詞庫轉換：寫出 CSV、原檔保留",
				Files.exists(old.resolve("known_terms.csv")) && Files.exists(old.resolve("known_terms.txt")));
		check("舊版詞庫轉換：重開後一樣", new UserData(old).knownTerms().equals(Set.of("api", "swing")));

		// 改名與刪除
		Path dir = Files.createTempDirectory("thinkclear-known");
		UserData d = new UserData(dir);
		d.importKnown(List.of(new KnownTerm("2026-12-14 09:00", "Swing"), new KnownTerm("2026-12-15 10:00", "API"),
				new KnownTerm("2026-12-15 11:30", "sortKey"), new KnownTerm("", "深度排序")));
		d.addUnknown("JTree", "用 JTree 顯示資料夾");
		check("改名保留原本的日期", d.renameKnown("swing", "Swing 介面")
				&& d.knownEntries().get(0).equals(new KnownTerm("2026-12-14 09:00", "Swing 介面")));
		check("改名和別的詞重複時拒絕", !d.renameKnown("API", "sortkey"));
		check("錯誤輸入：改成空白時拒絕", !d.renameKnown("API", "   "));
		check("錯誤輸入：改不存在的詞", !d.renameKnown("沒有這個詞", "X"));
		check("只改大小寫可以", d.renameKnown("api", "Api") && d.knownTerms().contains("api"));
		check("改名成生詞本裡的詞，生詞本移除", d.renameKnown("Api", "JTree") && d.unknownTerms().isEmpty());
		check("一次刪除多個，回傳刪掉的數量", d.removeKnown(List.of("JTree", "深度排序", "不在詞庫")) == 2);
		check("刪除後重開也不見", new UserData(dir).knownTerms().equals(Set.of("swing 介面", "sortkey")));

		// 匯出再匯入（Excel 存的 CSV 有 BOM）
		Path csv = dir.resolve("export.csv");
		d.exportKnown(csv);
		check("匯出的 CSV 開頭有 BOM", Files.readString(csv, StandardCharsets.UTF_8).startsWith("﻿加入日期,詞"));
		check("匯出再讀回內容相同", UserData.readTermFile(csv, "").equals(d.knownEntries()));
		UserData other = new UserData(Files.createTempDirectory("thinkclear-import"));
		other.addKnown("sortKey");
		check("匯入時已經有的詞略過", other.importKnown(UserData.readTermFile(csv, "")) == 1);
		Path txt = dir.resolve("words.txt");
		Files.write(txt, List.of("Highlighter", "", "a,b"), StandardCharsets.UTF_8);
		List<KnownTerm> fromTxt = UserData.readTermFile(txt, "2026-12-15 12:00");
		check("純文字檔一行一個詞（含逗號也不拆）", fromTxt.equals(List.of(new KnownTerm("2026-12-15 12:00", "Highlighter"),
				new KnownTerm("2026-12-15 12:00", "a,b"))));
		Path blank = dir.resolve("blank.txt");
		Files.write(blank, List.of("", "  "), StandardCharsets.UTF_8);
		check("錯誤輸入：空白檔匯入 0 個", other.importKnown(UserData.readTermFile(blank)) == 0);

		// 分資料夾
		LocalDate today = LocalDate.of(2026, 12, 15);
		List<KnownTerm> terms = List.of(new KnownTerm("2026-12-14 09:00", "Swing"),
				new KnownTerm("2026-12-15 10:00", "API"), new KnownTerm("2026-12-15 11:30", "sortKey"),
				new KnownTerm("", "深度排序"), new KnownTerm("2026-11-30 08:00", "module-info.java"),
				new KnownTerm("2025-12-31 23:59", "2.5D"));
		List<Folder> byDate = TermFolders.group(terms, By.DATE, "", today);
		check("依日期：新的日期在上、沒日期的在最後", names(byDate).equals(List.of("2026-12-15（今天）", "2026-12-14（昨天）",
				"2026-11-30", "2025-12-31", TermFolders.NO_DATE)));
		check("依日期：同一天新加入的在上", byDate.get(0).terms().get(0).term().equals("sortKey"));
		check("依字首：A–Z、數字、中文", names(TermFolders.group(terms, By.INITIAL, "", today))
				.equals(List.of("A", "M", "S", TermFolders.DIGITS, TermFolders.OTHERS)));
		check("依字首：同一個資料夾依名稱排序", TermFolders.group(terms, By.INITIAL, "", today).get(2).terms().stream()
				.map(KnownTerm::term).toList().equals(List.of("sortKey", "Swing")));
		check("依類型", names(TermFolders.group(terms, By.KIND, "", today))
				.equals(List.of("程式與檔名", "縮寫", "英文詞", "中文詞")));
		check("類型判斷：檔名、駝峰、縮寫", TermFolders.kind("module-info.java").equals("程式與檔名")
				&& TermFolders.kind("sortKey").equals("程式與檔名") && TermFolders.kind("API").equals("縮寫")
				&& TermFolders.kind("Swing").equals("英文詞"));
		check("搜尋不分大小寫，空資料夾不顯示",
				names(TermFolders.group(terms, By.DATE, "S", today)).equals(List.of("2026-12-15（今天）", "2026-12-14（昨天）")));
		check("邊界：空詞庫沒有資料夾", TermFolders.group(List.of(), By.DATE, "", today).isEmpty());
	}

	private static List<String> names(List<Folder> folders) {
		return folders.stream().map(Folder::name).toList();
	}

	// ------------------------------------------------------------------ 工具

	private static boolean has(String text, Mode mode, IssueType type, String flagged) {
		return A.analyze(text, mode, Set.of()).stream().anyMatch(i -> i.type() == type && i.text().equals(flagged));
	}

	private static boolean hasType(String text, Mode mode, IssueType type) {
		return count(text, mode, type) > 0;
	}

	private static long count(String text, Mode mode, IssueType type) {
		return A.analyze(text, mode, Set.of()).stream().filter(i -> i.type() == type).count();
	}

	private static void check(String name, boolean ok) {
		if (ok) {
			passed++;
			System.out.println("  通過  " + name);
		} else {
			failed++;
			System.out.println("✗ 失敗  " + name);
		}
	}
}
