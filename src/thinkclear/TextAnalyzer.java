package thinkclear;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 規則引擎：文字進、提示清單出。不碰任何介面，方便單獨測試。
 *
 * 規則只能抓到「表面的訊號」（術語、公式、長句、特定字眼），不會真正理解內容；
 * 最後算數的是使用者自己按的「懂／不懂」。
 */
public class TextAnalyzer {

	/** 文字中的一段範圍 [start, end) */
	public record Span(int start, int end) {
		public boolean contains(int pos) {
			return pos >= start && pos < end;
		}

		public boolean overlaps(Span o) {
			return start < o.end && o.start < end;
		}

		public String of(String s) {
			return s.substring(start, end);
		}
	}

	/** 長句門檻：超過幾個字（不含空白） */
	public static final int LONG_CHARS = 70;
	/** 長句門檻：超過幾個逗號 */
	public static final int LONG_COMMAS = 3;

	/** 英文或程式字詞；檔名（module-info.java）當成一個詞 */
	private static final Pattern CODE_TOKEN = Pattern
			.compile("(?<![A-Za-z0-9_.\\-])[A-Za-z][A-Za-z0-9_]*(?:[-.][A-Za-z0-9_]+)*(?:\\(\\))?");
	/**
	 * 中文術語只在「叫做／稱為／所謂」後面才算（一般的「」多半是引用字詞或按鈕名稱，
	 * 粗體多半是強調，都不當術語）；`code` 一律當術語。
	 */
	private static final Pattern QUOTED = Pattern
			.compile("(?:叫做|叫作|稱為|稱作|所謂的?)\\s*「([^「」，。！？、\\s]{2,10})」|`([^`\\s]{2,30})`");
	private static final Pattern LEAP = Pattern
			.compile("顯然|當然|很簡單|很明顯|(?<!難)不難|一看就|自然就|理所當然|眾所周知|直接就|只要[^。，！？\\n]{1,15}就");
	private static final Pattern VAGUE_WORD = Pattern
			.compile("可能|好像|應該|大概|也許|似乎|一些|某些|東西|之類|等等|差不多|還好|有點|很多|不少|盡量|適當");
	private static final Pattern VAGUE_REF = Pattern.compile("^(這個|那個|這些|那些|這樣|那樣|它們|它|上述|前者|後者)");
	private static final Pattern CONCLUSION = Pattern.compile("所以|因此|建議|必須|一定要|最好|決定");
	private static final Pattern REASON = Pattern.compile("因為|由於|原因|理由|為了|既然");
	/** 兩個運算元中間夾著運算符號，例如 a = b、x * 2 */
	private static final Pattern FORMULA_OP = Pattern
			.compile("[A-Za-z0-9_)\\]]\\s*(==|!=|<=|>=|\\+=|-=|=|\\*|\\^|×|÷)\\s*[-A-Za-z0-9_(\\[]");
	/** 看起來像程式的行：分號結尾、大括號、箭頭 */
	private static final Pattern CODE_LINE = Pattern.compile(";\\s*$|\\{\\s*$|^\\s*\\}|->|::");
	/** 句首的清單符號、標題符號、引用符號 */
	private static final Pattern LIST_MARKER = Pattern.compile("^(\\s*(?:[-*+]|\\d+[.)、]|#{1,6}|>)\\s+)");
	/** 術語後面接著這些字，就當作文中已經解釋過 */
	private static final String[] EXPLAIN_AFTER = { "是指", "就是", "指的是", "意思是", "代表", "也就是", "（", "：", ":" };
	private static final Set<String> STOP_WORDS = Set.of("a", "an", "the", "and", "or", "of", "to", "in", "on", "is",
			"it", "for", "with", "ok", "vs", "etc", "by", "as", "at", "be", "if", "no", "yes");
	private static final String SENTENCE_END = "。！？!?；;\n";

	// ------------------------------------------------------------------ 切段與切句

	/** 段落：用空行切開的區塊（邊看邊分析一次看一段）。 */
	public static List<Span> paragraphs(String text) {
		List<Span> result = new ArrayList<>();
		int pos = 0, start = -1, lastEnd = -1;
		while (pos <= text.length()) {
			int nl = text.indexOf('\n', pos);
			int lineEnd = nl < 0 ? text.length() : nl;
			boolean blank = text.substring(pos, lineEnd).isBlank();
			if (!blank) {
				if (start < 0) {
					start = pos;
				}
				lastEnd = lineEnd;
			} else if (start >= 0) {
				result.add(new Span(start, lastEnd));
				start = -1;
			}
			if (nl < 0) {
				break;
			}
			pos = nl + 1;
		}
		if (start >= 0) {
			result.add(new Span(start, lastEnd));
		}
		return result;
	}

	/** 句子：以 。！？；與換行切開，去掉句首的空白與清單符號。 */
	public static List<Span> sentences(String text) {
		List<Span> result = new ArrayList<>();
		int start = 0;
		for (int i = 0; i <= text.length(); i++) {
			boolean end = i == text.length() || SENTENCE_END.indexOf(text.charAt(i)) >= 0;
			if (!end) {
				continue;
			}
			int stop = i < text.length() && text.charAt(i) != '\n' ? i + 1 : i; // 句尾標點算在句子裡
			// 連續的句尾標點（例如「？！」）併進同一句
			while (stop < text.length() && SENTENCE_END.indexOf(text.charAt(stop)) >= 0 && text.charAt(stop) != '\n') {
				stop++;
				i++;
			}
			addTrimmed(text, start, stop, result);
			start = stop;
		}
		return result;
	}

	private static void addTrimmed(String text, int s, int e, List<Span> out) {
		while (s < e && Character.isWhitespace(text.charAt(s))) {
			s++;
		}
		Matcher m = LIST_MARKER.matcher(text.substring(s, e));
		if (m.find()) {
			s += m.end();
		}
		while (e > s && Character.isWhitespace(text.charAt(e - 1))) {
			e--;
		}
		if (e > s) {
			out.add(new Span(s, e));
		}
	}

	// ------------------------------------------------------------------ 分析

	/**
	 * 分析整篇文字。
	 *
	 * @param knownTerms 使用者已經懂的術語（小寫），不會被標出來
	 */
	public List<Issue> analyze(String text, Mode mode, Set<String> knownTerms) {
		List<Issue> issues = new ArrayList<>();
		List<Span> paragraphs = paragraphs(text);
		List<Span> sentences = sentences(text);

		// 1. 公式／程式碼：先找出來，其他規則會跳過這些範圍
		List<Span> codeSpans = findCode(text);
		if (IssueType.FORMULA.appliesTo(mode)) {
			for (Span s : codeSpans) {
				issues.add(issue(IssueType.FORMULA, s, text, s.of(text).strip()));
			}
		}

		// 2. 術語
		if (IssueType.TERM.appliesTo(mode)) {
			findTerms(text, codeSpans, knownTerms, sentences, issues);
		}

		// 3. 逐句檢查
		Span prev = null;
		for (Span s : sentences) {
			if (overlapsAny(s, codeSpans)) {
				prev = s;
				continue;
			}
			String sen = s.of(text);
			boolean tableRow = sen.startsWith("|");
			Span para = containing(paragraphs, s.start());
			boolean firstInParagraph = para != null && firstSentenceStart(sentences, para) == s.start();
			boolean prevSameParagraph = prev != null && para != null && para.contains(prev.start());

			if (IssueType.LONG_SENTENCE.appliesTo(mode) && !tableRow && isLong(sen)) {
				issues.add(new Issue(IssueType.LONG_SENTENCE, s.start(), s.end(), sen, sen));
			}
			if (IssueType.LEAP.appliesTo(mode)) {
				addMatches(IssueType.LEAP, LEAP, text, s, issues);
			}
			if (IssueType.VAGUE_REFERENCE.appliesTo(mode) && !tableRow) {
				// 看懂別人的文字：只檢查段落的第一句（段落中間的「這個」通常就是指上一句）
				if (mode == Mode.SELF || firstInParagraph) {
					Matcher m = VAGUE_REF.matcher(sen);
					if (m.find()) {
						issues.add(new Issue(IssueType.VAGUE_REFERENCE, s.start(), s.start() + m.end(), m.group(),
								sen));
					}
				}
			}
			if (IssueType.VAGUE_WORD.appliesTo(mode)) {
				addMatches(IssueType.VAGUE_WORD, VAGUE_WORD, text, s, issues);
			}
			if (IssueType.NO_REASON.appliesTo(mode) && CONCLUSION.matcher(sen).find() && !REASON.matcher(sen).find()
					&& !(prevSameParagraph && REASON.matcher(prev.of(text)).find())) {
				issues.add(new Issue(IssueType.NO_REASON, s.start(), s.end(), sen, sen));
			}
			if (IssueType.OPEN_QUESTION.appliesTo(mode) && (sen.endsWith("？") || sen.endsWith("?"))) {
				issues.add(new Issue(IssueType.OPEN_QUESTION, s.start(), s.end(), sen, sen));
			}
			prev = s;
		}

		issues.sort(Comparator.comparingInt(Issue::start).thenComparingInt(Issue::end));
		return issues;
	}

	private static boolean isLong(String sentence) {
		int chars = 0, commas = 0;
		for (int i = 0; i < sentence.length(); i++) {
			char c = sentence.charAt(i);
			if (!Character.isWhitespace(c)) {
				chars++;
			}
			if (c == '，' || (c == ',' && besideChinese(sentence, i))) {
				commas++;
			}
		}
		return chars > LONG_CHARS || commas > LONG_COMMAS;
	}

	/**
	 * 半形逗號旁邊（跳過空白）有中文字，才當成分句的逗號。
	 * 公式或英文裡的列舉（Z₁, Z₂, ..., Zₖ、x, y）不算，否則一個短短的定義會被當成長句。
	 */
	private static boolean besideChinese(String s, int comma) {
		int p = comma - 1;
		while (p >= 0 && Character.isWhitespace(s.charAt(p))) {
			p--;
		}
		int n = comma + 1;
		while (n < s.length() && Character.isWhitespace(s.charAt(n))) {
			n++;
		}
		return (p >= 0 && isChinese(s.charAt(p))) || (n < s.length() && isChinese(s.charAt(n)));
	}

	private static boolean isChinese(char c) {
		return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
	}

	/** 找出程式碼區塊（``` 包起來的）與看起來像公式或程式的行，相鄰的行合併成一段。 */
	static List<Span> findCode(String text) {
		List<Span> spans = new ArrayList<>();
		int pos = 0;
		boolean inFence = false;
		int fenceStart = -1;
		Span pending = null;
		while (pos <= text.length()) {
			int nl = text.indexOf('\n', pos);
			int lineEnd = nl < 0 ? text.length() : nl;
			String line = text.substring(pos, lineEnd);
			String trimmed = line.strip();
			if (trimmed.startsWith("```")) {
				if (inFence) {
					if (fenceStart < pos) {
						spans.add(new Span(fenceStart, Math.max(fenceStart, pos - 1)));
					}
					inFence = false;
				} else {
					if (pending != null) {
						spans.add(pending);
						pending = null;
					}
					inFence = true;
					fenceStart = nl < 0 ? lineEnd : nl + 1;
				}
			} else if (!inFence) {
				boolean code = !trimmed.isEmpty() && !trimmed.startsWith("|")
						&& (FORMULA_OP.matcher(trimmed).find() || CODE_LINE.matcher(trimmed).find());
				if (code) {
					int s = pos + (line.length() - line.stripLeading().length());
					int e = pos + line.stripTrailing().length();
					pending = pending == null ? new Span(s, e) : new Span(pending.start(), e);
				} else if (pending != null) {
					spans.add(pending);
					pending = null;
				}
			}
			if (nl < 0) {
				break;
			}
			pos = nl + 1;
		}
		if (pending != null) {
			spans.add(pending);
		}
		if (inFence && fenceStart < text.length()) {
			spans.add(new Span(fenceStart, text.length()));
		}
		spans.removeIf(s -> s.end() <= s.start() || s.of(text).isBlank());
		return spans;
	}

	private void findTerms(String text, List<Span> codeSpans, Set<String> knownTerms, List<Span> sentences,
			List<Issue> out) {
		Set<String> seen = new HashSet<>();
		List<Span> candidates = new ArrayList<>();
		List<String> words = new ArrayList<>();
		Matcher q = QUOTED.matcher(text);
		while (q.find()) {
			int g = q.group(1) != null ? 1 : 2;
			candidates.add(new Span(q.start(g), q.end(g)));
			words.add(q.group(g));
		}
		Matcher m = CODE_TOKEN.matcher(text);
		while (m.find()) {
			candidates.add(new Span(m.start(), m.end()));
			words.add(m.group());
		}
		// 依出現位置排序，只標第一次出現
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < candidates.size(); i++) {
			order.add(i);
		}
		order.sort(Comparator.comparingInt(i -> candidates.get(i).start()));
		for (int i : order) {
			Span s = candidates.get(i);
			String word = words.get(i);
			String key = Issue.normalizeTerm(word);
			if (key.length() < 2 || STOP_WORDS.contains(key) || key.startsWith("http") || seen.contains(key)
					|| knownTerms.contains(key) || overlapsAny(s, codeSpans) || isPathLike(text, s, word)
					|| !hasLetter(word)) {
				continue;
			}
			seen.add(key);
			if (explained(text, word)) {
				continue;
			}
			Span sen = containing(sentences, s.start());
			out.add(new Issue(IssueType.TERM, s.start(), s.end(), word, sen == null ? word : sen.of(text)));
		}
	}

	/** 術語後面緊接著「是指」「就是」「（」「：」等，就當作文中已經解釋過。 */
	static boolean explained(String text, String term) {
		int i = -1;
		while ((i = text.indexOf(term, i + 1)) >= 0) {
			int j = i + term.length();
			while (j < text.length() && " 」`*\"'".indexOf(text.charAt(j)) >= 0) {
				j++;
			}
			String after = text.substring(j, Math.min(text.length(), j + 4));
			for (String e : EXPLAIN_AFTER) {
				if (after.startsWith(e)) {
					return true;
				}
			}
			// 半形括號後面接中文，例如 Highlighter(標記器)
			if (after.length() > 1 && after.charAt(0) == '(' && isCjk(after.charAt(1))) {
				return true;
			}
		}
		return false;
	}

	/** 路徑或環境變數的一部分（C:\Users\…、%USERPROFILE%、src/thinkclear）不當術語。 */
	private static boolean isPathLike(String text, Span s, String word) {
		if (word.contains("\\") || word.contains("/")) {
			return true;
		}
		char before = s.start() > 0 ? text.charAt(s.start() - 1) : ' ';
		char after = s.end() < text.length() ? text.charAt(s.end()) : ' ';
		return "\\/%:".indexOf(before) >= 0 || "\\/%".indexOf(after) >= 0;
	}

	private static boolean hasLetter(String word) {
		return word.codePoints().anyMatch(Character::isLetter);
	}

	private static boolean isCjk(char c) {
		return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
	}

	private static void addMatches(IssueType type, Pattern p, String text, Span sentence, List<Issue> out) {
		String sen = sentence.of(text);
		Matcher m = p.matcher(sen);
		while (m.find()) {
			out.add(new Issue(type, sentence.start() + m.start(), sentence.start() + m.end(), m.group(), sen));
		}
	}

	private static Issue issue(IssueType type, Span s, String text, String context) {
		return new Issue(type, s.start(), s.end(), s.of(text), context);
	}

	private static boolean overlapsAny(Span s, List<Span> spans) {
		for (Span o : spans) {
			if (s.overlaps(o)) {
				return true;
			}
		}
		return false;
	}

	public static Span containing(List<Span> spans, int pos) {
		for (Span s : spans) {
			if (s.contains(pos)) {
				return s;
			}
		}
		return null;
	}

	private static int firstSentenceStart(List<Span> sentences, Span para) {
		for (Span s : sentences) {
			if (para.contains(s.start())) {
				return s.start();
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ 分數

	/**
	 * 清晰度分數：100 減去「每 100 字的加權提示數 × 6」，最低 0 分。
	 * 手動標記的不算（那是你的判斷，不是文字本身的問題）。
	 */
	public static int clarityScore(List<Issue> issues, String text) {
		int chars = 0;
		for (int i = 0; i < text.length(); i++) {
			if (!Character.isWhitespace(text.charAt(i))) {
				chars++;
			}
		}
		if (chars == 0) {
			return 100;
		}
		double weighted = 0;
		for (Issue is : issues) {
			weighted += is.type().weight;
		}
		double per100 = weighted / (Math.max(chars, 100) / 100.0);
		return (int) Math.max(0, Math.round(100 - 6 * per100));
	}
}
