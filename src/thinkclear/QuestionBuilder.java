package thinkclear;

import java.util.List;

/** 把標記為「不懂」的地方組成一段可以直接貼給 AI 的追問。 */
public final class QuestionBuilder {

	private QuestionBuilder() {
	}

	public static String build(List<Issue> unknown, Mode mode) {
		if (unknown.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		sb.append(mode == Mode.READING ? "我讀了你的回答，有以下地方看不懂，請用簡單的方式說明（可以的話舉例）：\n"
				: "我在整理自己的想法，以下地方還沒想清楚，請幫我一起釐清：\n");
		for (int i = 0; i < unknown.size(); i++) {
			sb.append(i + 1).append(". ").append(unknown.get(i).question()).append('\n');
		}
		return sb.toString();
	}
}
