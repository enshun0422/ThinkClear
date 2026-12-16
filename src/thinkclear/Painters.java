package thinkclear;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import javax.swing.text.JTextComponent;
import javax.swing.text.LayeredHighlighter;
import javax.swing.text.Position;
import javax.swing.text.View;

/** 文字上色用的各種畫筆。 */
public final class Painters {

	private Painters() {
	}

	/** 一般提示：淡淡的底色。 */
	public static Highlighter.HighlightPainter hint(Color c, int alpha) {
		return new DefaultHighlighter.DefaultHighlightPainter(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
	}

	/** 標記「不懂」：紅色底色 + 紅色底線，一眼就看得出來。 */
	public static final Highlighter.HighlightPainter UNKNOWN = new UnderlinePainter(new Color(255, 130, 130, 140),
			new Color(220, 40, 40));

	/** 右邊清單選到的提示：深色外框。 */
	public static final Highlighter.HighlightPainter SELECTED = new UnderlinePainter(new Color(90, 150, 255, 90),
			new Color(30, 90, 220));

	/** 一行一行畫底色與底線（跨行的範圍也能正確畫出）。 */
	private static class UnderlinePainter extends LayeredHighlighter.LayerPainter {
		private final Color fill;
		private final Color line;

		UnderlinePainter(Color fill, Color line) {
			this.fill = fill;
			this.line = line;
		}

		@Override
		public void paint(Graphics g, int p0, int p1, Shape bounds, JTextComponent c) {
			// 不使用：由 paintLayer 逐行處理
		}

		@Override
		public Shape paintLayer(Graphics g, int offs0, int offs1, Shape bounds, JTextComponent c, View view) {
			try {
				Shape shape = view.modelToView(offs0, Position.Bias.Forward, offs1, Position.Bias.Backward, bounds);
				Rectangle r = shape instanceof Rectangle rect ? rect : shape.getBounds();
				g.setColor(fill);
				g.fillRect(r.x, r.y, r.width, r.height);
				g.setColor(line);
				g.fillRect(r.x, r.y + r.height - 2, r.width, 2);
				return r;
			} catch (BadLocationException e) {
				return null;
			}
		}
	}

	/** 邊看邊分析時，把目前這一段框起來，左邊加一條藍色的提示條。 */
	public static final Highlighter.HighlightPainter PARAGRAPH = new Highlighter.HighlightPainter() {
		@Override
		public void paint(Graphics g, int p0, int p1, Shape bounds, JTextComponent c) {
			try {
				Rectangle2D a = c.modelToView2D(p0);
				Rectangle2D b = c.modelToView2D(Math.max(p0, p1));
				if (a == null || b == null) {
					return;
				}
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				double top = a.getY() - 5;
				double bottom = b.getY() + b.getHeight() + 5;
				double left = 4;
				double width = c.getWidth() - 10;
				g2.setColor(new Color(235, 243, 255));
				g2.fill(new RoundRectangle2D.Double(left, top, width, bottom - top, 12, 12));
				g2.setColor(new Color(120, 165, 240));
				g2.setStroke(new BasicStroke(1.5f));
				g2.draw(new RoundRectangle2D.Double(left, top, width, bottom - top, 12, 12));
				g2.setColor(new Color(60, 120, 230));
				g2.fill(new RoundRectangle2D.Double(left, top, 4, bottom - top, 4, 4));
				g2.dispose();
			} catch (BadLocationException e) {
				// 範圍超出文件（文字剛被修改）：這一幀先不畫
			}
		}
	};
}
