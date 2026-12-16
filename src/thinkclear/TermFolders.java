package thinkclear;

import java.text.Collator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import thinkclear.UserData.KnownTerm;

/**
 * 詞庫的檔案管理：把詞分到「資料夾」裡。只負責分組與排序，不碰介面，方便測試。
 * <ul>
 * <li>依日期（預設）：每個加入日期一個資料夾，最新的在最上面；舊版轉過來、沒有日期的放最後</li>
 * <li>依字首：A–Z 各一個資料夾，數字一個，中文與其他一個</li>
 * <li>依類型：程式與檔名、縮寫、英文詞、中文詞</li>
 * </ul>
 */
public final class TermFolders {

	/** 管理方式 */
	public enum By {
		DATE("依日期"), INITIAL("依字首"), KIND("依類型");

		public final String label;

		By(String label) {
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	/** 一個資料夾：名稱與裡面的詞 */
	public record Folder(String name, List<KnownTerm> terms) {
	}

	public static final String NO_DATE = "日期不明（舊版詞庫）";
	public static final String DIGITS = "0–9";
	public static final String OTHERS = "中文與其他";
	private static final List<String> KINDS = List.of("程式與檔名", "縮寫", "英文詞", "中文詞");

	private static final Collator COLLATOR = Collator.getInstance(Locale.TAIWAN);
	private static final Comparator<KnownTerm> BY_NAME = Comparator
			.comparing((KnownTerm k) -> k.term().toLowerCase(Locale.ROOT), COLLATOR);
	/** 新加入的在上面；同一分鐘加入的依名稱 */
	private static final Comparator<KnownTerm> NEWEST_FIRST = Comparator.comparing(KnownTerm::date)
			.reversed().thenComparing(BY_NAME);

	private TermFolders() {
	}

	/**
	 * 分組。
	 *
	 * @param filter 只留下含有這段文字的詞（不分大小寫）；空字串表示全部
	 * @param today  用來標出「今天」「昨天」
	 * @return 依顯示順序排好的資料夾，空的資料夾不會出現
	 */
	public static List<Folder> group(Collection<KnownTerm> terms, By by, String filter, LocalDate today) {
		String f = filter == null ? "" : filter.strip().toLowerCase(Locale.ROOT);
		// key 決定資料夾的順序
		Map<String, List<KnownTerm>> map = new TreeMap<>();
		for (KnownTerm k : terms) {
			if (f.isEmpty() || k.term().toLowerCase(Locale.ROOT).contains(f)) {
				map.computeIfAbsent(sortKey(k, by), x -> new ArrayList<>()).add(k);
			}
		}
		List<Folder> out = new ArrayList<>();
		for (Map.Entry<String, List<KnownTerm>> e : map.entrySet()) {
			List<KnownTerm> list = e.getValue();
			list.sort(by == By.DATE ? NEWEST_FIRST : BY_NAME);
			out.add(new Folder(folderName(e.getKey(), by, today), List.copyOf(list)));
		}
		return out;
	}

	/** 資料夾排序用的 key：TreeMap 依字串排序，所以前面加上數字控制順序 */
	private static String sortKey(KnownTerm k, By by) {
		return switch (by) {
		case DATE -> {
			String d = day(k);
			// 日期新的在前：用 9 的補數反轉；沒有日期的排最後
			yield d.isEmpty() ? "9" : "0" + invert(d);
		}
		case INITIAL -> {
			String i = initial(k.term());
			yield (i.equals(OTHERS) ? "2" : i.equals(DIGITS) ? "1" : "0") + i;
		}
		case KIND -> KINDS.indexOf(kind(k.term())) + kind(k.term());
		};
	}

	private static String folderName(String key, By by, LocalDate today) {
		return switch (by) {
		case DATE -> {
			if (key.equals("9")) {
				yield NO_DATE;
			}
			String d = invert(key.substring(1));
			if (d.equals(today.toString())) {
				yield d + "（今天）";
			}
			yield d.equals(today.minusDays(1).toString()) ? d + "（昨天）" : d;
		}
		case INITIAL, KIND -> key.substring(1);
		};
	}

	/** 加入日期的「年-月-日」部分；沒有日期回傳空字串 */
	public static String day(KnownTerm k) {
		String d = k.date().strip();
		return d.length() >= 10 ? d.substring(0, 10) : "";
	}

	private static String invert(String date) {
		StringBuilder sb = new StringBuilder();
		for (char c : date.toCharArray()) {
			sb.append(Character.isDigit(c) ? (char) ('9' - c + '0') : c);
		}
		return sb.toString();
	}

	/** 字首資料夾：英文字母（大寫）、0–9，或中文與其他 */
	public static String initial(String term) {
		if (term.isEmpty()) {
			return OTHERS;
		}
		char c = term.charAt(0);
		if (c < 128 && Character.isLetter(c)) {
			return String.valueOf(Character.toUpperCase(c));
		}
		return c < 128 && Character.isDigit(c) ? DIGITS : OTHERS;
	}

	/** 類型資料夾 */
	public static String kind(String term) {
		boolean ascii = term.chars().anyMatch(c -> c < 128 && Character.isLetter(c));
		if (!ascii) {
			return "中文詞";
		}
		// 檔名、套件名（module-info.java、java.awt）、底線命名、駝峰命名（sortKey）、函式（f()）
		if (term.matches(".*[A-Za-z0-9][._\\-][A-Za-z0-9].*") || term.matches(".*[a-z][A-Z].*")
				|| term.endsWith("()")) {
			return "程式與檔名";
		}
		if (term.matches("[A-Z0-9]{2,}")) {
			return "縮寫";
		}
		return "英文詞";
	}
}
