package hu.oasys.deviceport;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Deque;

/** Minimal neon telemetry graph with no external chart dependency. */
public final class SparklineView extends View {
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Deque<Float> values = new ArrayDeque<>();
    private int lineColor = 0xffff8a16;

    public SparklineView(Context context) { super(context); init(); }
    public SparklineView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        grid.setColor(0x44333b49);
        grid.setStrokeWidth(1f);
        line.setColor(lineColor);
        line.setStrokeWidth(2.5f);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        glow.setColor(lineColor);
        glow.setAlpha(70);
        glow.setStrokeWidth(7f);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        addValue(0);
    }

    public void setLineColor(int color) {
        lineColor = color;
        line.setColor(color);
        glow.setColor(color);
        invalidate();
    }

    public void addValue(float value) {
        values.addLast(Math.max(0, Math.min(100, value)));
        while (values.size() > 48) values.removeFirst();
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        for (int i = 1; i < 4; i++) canvas.drawLine(0, h * i / 4f, w, h * i / 4f, grid);
        if (values.size() < 2) return;
        Path path = new Path();
        int count = values.size();
        int i = 0;
        for (Float value : values) {
            float x = count <= 1 ? 0 : (w - 4f) * i / (count - 1f) + 2f;
            float y = h - 4f - (h - 8f) * value / 100f;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            i++;
        }
        canvas.drawPath(path, glow);
        canvas.drawPath(path, line);
    }
}