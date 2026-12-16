package thinkclear;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 使用者資料（存在 %USERPROFILE%\.thinkclear\，全部是純文字）：
 * <ul>
 * <li>known_terms.csv：我的詞庫（加入日期、詞）</li>
 * <li>unknown_terms.csv：生詞本（日期、詞、出處句）</li>
 * <li>history.csv：每次分析的紀錄（日期、類型、字數、分數、提示數）</li>
 * </ul>
 * 每次變更都立刻寫回檔案，關掉程式也不會遺失。
 * 舊版的詞庫 known_terms.txt（一行一個詞，沒有日期）第一次啟動時會自動轉成 known_terms.csv，原檔保留不動。
 */
public class UserData {

	/** 生詞本的一筆紀錄 */
	public record UnknownTerm(String date, String term, String context) {
	}

	/** 詞庫的一筆紀錄；date 是加入的時間，舊版轉過來的詞沒有日期（空字串） */
	public record KnownTerm(String date, String term) {
		public String key() {
			return Issue.normalizeTerm(term);
		}
	}

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}( \\d{2}:\\d{2})?");
	private static final String KNOWN_HEADER = "加入日期,詞";

	private final Path knownFile;
	private final Path legacyKnownFile;
	private final Path unknownFile;
	private final Path historyFile;
	/** key 是正規化（小寫）後的詞 */
	private final Map<String, KnownTerm> known = new LinkedHashMap<>();
	private final List<UnknownTerm> unknown = new ArrayList<>();

	public UserData(Path dir) {
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		knownFile = dir.resolve("known_terms.csv");
		legacyKnownFile = dir.resolve("known_terms.txt");
		unknownFile = dir.resolve("unknown_terms.csv");
		historyFile = dir.resolve("history.csv");
		load();
	}

	/** 預設的資料夾：使用者家目錄下的 .thinkclear */
	public static Path defaultDir() {
		return Path.of(System.getProperty("user.home"), ".thinkclear");
	}

	private void load() {
		try {
			if (Files.exists(knownFile)) {
				for (KnownTerm k : readTermFile(knownFile, "")) {
					known.putIfAbsent(k.key(), k);
				}
			} else if (Files.exists(legacyKnownFile)) {
				// 舊版詞庫沒有記日期：轉過來的詞日期留空，歸到「日期不明」
				for (String line : Files.readAllLines(legacyKnownFile, StandardCharsets.UTF_8)) {
					if (!line.isBlank()) {
						KnownTerm k = new KnownTerm("", line.strip());
						known.putIfAbsent(k.key(), k);
					}
				}
				saveKnown();
			}
			if (Files.exists(unknownFile)) {
				for (String line : Files.readAllLines(unknownFile, StandardCharsets.UTF_8)) {
					List<String> f = Csv.parseLine(line);
					if (f.size() >= 3 && !f.get(0).equals("日期")) {
						unknown.add(new UnknownTerm(f.get(0), f.get(1), f.get(2)));
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String now() {
		return LocalDateTime.now().format(TIME);
	}

	// ------------------------------------------------------------------ 詞庫

	/** 詞庫裡所有的詞（小寫），分析時用來略過已經懂的術語 */
	public Set<String> knownTerms() {
		return Collections.unmodifiableSet(known.keySet());
	}

	/** 詞庫的每一筆紀錄（含加入日期），依加入順序 */
	public List<KnownTerm> knownEntries() {
		return List.copyOf(known.values());
	}

	public void addKnown(String term) {
		KnownTerm k = new KnownTerm(now(), term.strip());
		if (!k.key().isEmpty() && known.putIfAbsent(k.key(), k) == null) {
			// 懂了就從生詞本移除
			removeFromUnknown(k.key());
			saveKnown();
		}
	}

	public void removeKnown(String term) {
		removeKnown(List.of(term));
	}

	/** 一次刪除多個詞；回傳實際刪掉的數量 */
	public int removeKnown(Collection<String> terms) {
		int n = 0;
		for (String t : terms) {
			if (known.remove(Issue.normalizeTerm(t)) != null) {
				n++;
			}
		}
		if (n > 0) {
			saveKnown();
		}
		return n;
	}

	/**
	 * 重新命名，保留原本的加入日期。
	 *
	 * @return false 表示新名稱是空的、原本的詞不存在，或新名稱和詞庫裡別的詞重複
	 */
	public boolean renameKnown(String oldTerm, String newTerm) {
		String oldKey = Issue.normalizeTerm(oldTerm);
		String newKey = Issue.normalizeTerm(newTerm);
		KnownTerm old = known.get(oldKey);
		if (old == null || newKey.isEmpty() || (!newKey.equals(oldKey) && known.containsKey(newKey))) {
			return false;
		}
		// 保持原本的順序：重建一次 map
		Map<String, KnownTerm> copy = new LinkedHashMap<>(known);
		known.clear();
		copy.forEach((key, value) -> {
			if (key.equals(oldKey)) {
				known.put(newKey, new KnownTerm(old.date(), newTerm.strip()));
			} else {
				known.put(key, value);
			}
		});
		removeFromUnknown(newKey);
		saveKnown();
		return true;
	}

	/** 匯入：已經在詞庫裡的詞略過；回傳新加入的數量 */
	public int importKnown(List<KnownTerm> terms) {
		int n = 0;
		for (KnownTerm k : terms) {
			if (!k.key().isEmpty() && known.putIfAbsent(k.key(), k) == null) {
				removeFromUnknown(k.key());
				n++;
			}
		}
		if (n > 0) {
			saveKnown();
		}
		return n;
	}

	/** 匯出詞庫（和 known_terms.csv 同樣的格式，可以用 Excel 開啟） */
	public void exportKnown(Path file) {
		writeKnown(file, true);
	}

	/**
	 * 讀取詞庫檔：接受本程式匯出的 CSV（加入日期,詞），也接受一行一個詞的純文字檔。
	 * 純文字檔的詞沒有日期，記成 defaultDate。
	 */
	public static List<KnownTerm> readTermFile(Path file, String defaultDate) throws IOException {
		List<KnownTerm> out = new ArrayList<>();
		for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
			line = line.replace("﻿", ""); // Excel 存的 CSV 開頭會有 BOM
			if (line.isBlank() || line.strip().equals(KNOWN_HEADER)) {
				continue;
			}
			List<String> f = Csv.parseLine(line);
			if (f.size() >= 2 && (f.get(0).isBlank() || DATE.matcher(f.get(0).strip()).matches())
					&& !f.get(1).isBlank()) {
				out.add(new KnownTerm(f.get(0).strip(), f.get(1).strip()));
			} else {
				out.add(new KnownTerm(defaultDate, line.strip()));
			}
		}
		return out;
	}

	/** 匯入純文字檔時，沒有日期的詞記成匯入當下的時間 */
	public static List<KnownTerm> readTermFile(Path file) throws IOException {
		return readTermFile(file, now());
	}

	private void removeFromUnknown(String key) {
		if (unknown.removeIf(u -> Issue.normalizeTerm(u.term()).equals(key))) {
			saveUnknown();
		}
	}

	// ------------------------------------------------------------------ 生詞本

	public List<UnknownTerm> unknownTerms() {
		return Collections.unmodifiableList(unknown);
	}

	/** 記進生詞本；同一個詞只記一次。 */
	public void addUnknown(String term, String context) {
		String key = Issue.normalizeTerm(term);
		for (UnknownTerm u : unknown) {
			if (Issue.normalizeTerm(u.term()).equals(key)) {
				return;
			}
		}
		unknown.add(new UnknownTerm(now(), term.strip(), Issue.snippet(context, 80)));
		saveUnknown();
	}

	// ------------------------------------------------------------------ 歷史紀錄

	public void appendHistory(Mode mode, int chars, int score, int issues) {
		try {
			boolean header = !Files.exists(historyFile);
			StringBuilder sb = new StringBuilder();
			if (header) {
				sb.append("日期,類型,字數,清晰度,提示數\n");
			}
			sb.append(Csv.line(now(), mode.toString(), String.valueOf(chars), String.valueOf(score),
					String.valueOf(issues))).append('\n');
			Files.writeString(historyFile, sb, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
					StandardOpenOption.APPEND);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public List<String> historyLines() {
		try {
			return Files.exists(historyFile) ? Files.readAllLines(historyFile, StandardCharsets.UTF_8) : List.of();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// ------------------------------------------------------------------ 寫檔

	private void saveKnown() {
		writeKnown(knownFile, false);
	}

	/** bom：開頭加上 BOM，Excel 才會用 UTF-8 開啟（不加中文會變亂碼） */
	private void writeKnown(Path file, boolean bom) {
		List<String> lines = new ArrayList<>();
		lines.add(bom ? "﻿" + KNOWN_HEADER : KNOWN_HEADER);
		for (KnownTerm k : known.values()) {
			lines.add(Csv.line(k.date(), k.term()));
		}
		try {
			Files.write(file, lines, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void saveUnknown() {
		List<String> lines = new ArrayList<>();
		lines.add("日期,詞,出處");
		for (UnknownTerm u : unknown) {
			lines.add(Csv.line(u.date(), u.term(), u.context()));
		}
		try {
			Files.write(unknownFile, lines, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
