package thinkclear;

/** 分析的內容類型：不同類型啟用不同的規則。 */
public enum Mode {
	/** 看懂別人的文字：AI 的回答、講義、課本 */
	READING("看懂別人的文字"),
	/** 檢查自己的想法：自己寫的想法或報告草稿 */
	SELF("檢查自己的想法");

	private final String label;

	Mode(String label) {
		this.label = label;
	}

	@Override
	public String toString() {
		return label;
	}
}
