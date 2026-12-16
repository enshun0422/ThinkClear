package thinkclear;

/**
 * 一個「可能不清楚」的地方。
 *
 * @param type    種類
 * @param start   在原文中的起點（含）
 * @param end     在原文中的終點（不含）
 * @param text    被標出來的文字
 * @param context 所在的那一句（產生追問時當作上下文）
 */
public record Issue(IssueType type, int start, int end, String text, String context) {

	/** 用來記住使用者判斷（懂／不懂）的鍵：重新分析後位置會變，但鍵不變。 */
	public String key() {
		return type == IssueType.TERM ? "TERM|" + normalizeTerm(text) : type.name() + "|" + text + "|" + context;
	}

	/** 術語比對時忽略大小寫與結尾的 ()。 */
	public static String normalizeTerm(String term) {
		String t = term.strip().toLowerCase();
		return t.endsWith("()") ? t.substring(0, t.length() - 2) : t;
	}

	/** 依種類自動產生的追問句。 */
	public String question() {
		return switch (type) {
		case TERM -> "「" + text + "」是什麼意思？可以用簡單的話舉個例子嗎？";
		case FORMULA -> "「" + snippet(text, 30) + "」裡的每個符號代表什麼？可以代入數字示範一次嗎？";
		case LONG_SENTENCE -> "「" + snippet(text, 24) + "」這句可以拆成幾個步驟，一步一步說明嗎？";
		case LEAP -> "「" + snippet(context, 24) + "」這裡說「" + text + "」，中間省略了哪些步驟？";
		case VAGUE_REFERENCE -> "「" + snippet(context, 24) + "」開頭的「" + text + "」指的是什麼？";
		case VAGUE_WORD -> "「" + snippet(context, 24) + "」裡的「" + text + "」可以說得更具體嗎？例如用數字或例子？";
		case NO_REASON -> "「" + snippet(text, 24) + "」——為什麼？理由是什麼？";
		case OPEN_QUESTION -> "「" + snippet(text, 30) + "」這個問題還沒有答案，要先查什麼才能回答？";
		case MANUAL -> "「" + snippet(text, 40) + "」這段我看不懂，可以換個方式說明嗎？";
		};
	}

	/** 清單上顯示用的短文字 */
	public String preview() {
		return type == IssueType.TERM ? text : snippet(type == IssueType.LEAP || type == IssueType.VAGUE_WORD
				|| type == IssueType.VAGUE_REFERENCE ? text + "：" + context : text, 28);
	}

	/** 去掉 Markdown 的粗體與程式碼符號、把空白壓成一格，超過 n 個字就截斷並加上「…」。 */
	public static String snippet(String s, int n) {
		String t = s.replace("**", "").replace("`", "").strip().replaceAll("\\s+", " ");
		return t.length() <= n ? t : t.substring(0, n) + "…";
	}
}
