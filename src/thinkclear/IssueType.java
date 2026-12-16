package thinkclear;

import java.awt.Color;

/** 提示的種類：名稱、標示顏色、在清晰度分數裡的權重、適用的內容類型。 */
public enum IssueType {
	TERM("術語", new Color(170, 210, 255), 1.0, true, false),
	FORMULA("公式／程式碼", new Color(215, 195, 255), 1.5, true, false),
	LONG_SENTENCE("長句", new Color(255, 222, 160), 1.0, true, true),
	LEAP("省略步驟", new Color(255, 190, 190), 1.5, true, false),
	VAGUE_REFERENCE("指涉不清", new Color(255, 236, 140), 1.0, true, true),
	VAGUE_WORD("模糊用詞", new Color(215, 215, 215), 0.8, false, true),
	NO_REASON("沒有理由的結論", new Color(255, 180, 140), 1.5, false, true),
	OPEN_QUESTION("懸而未決的問題", new Color(190, 235, 190), 1.0, false, true),
	/** 使用者自己選取、標記「不懂」的地方（不算進分數） */
	MANUAL("我標記的", new Color(255, 140, 140), 0, true, true);

	public final String label;
	public final Color color;
	public final double weight;
	private final boolean forReading;
	private final boolean forSelf;

	IssueType(String label, Color color, double weight, boolean forReading, boolean forSelf) {
		this.label = label;
		this.color = color;
		this.weight = weight;
		this.forReading = forReading;
		this.forSelf = forSelf;
	}

	public boolean appliesTo(Mode mode) {
		return mode == Mode.READING ? forReading : forSelf;
	}
}
