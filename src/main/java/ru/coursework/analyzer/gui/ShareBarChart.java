package ru.coursework.analyzer.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.shape.Circle;
import javafx.scene.text.Text;

/** Linear percentage bars with readable values and non-proportional endpoint markers. */
final class ShareBarChart extends BarChart<String, Number> {
    private final List<Node> annotations = new ArrayList<>();

    /** Keeps the common 0–100 scale; markers never change the represented bar height. */
    ShareBarChart() {
        super(new CategoryAxis(), new NumberAxis(0, 100, 20));
    }

    /** Positions labels inside the plot even at 0% and 100%, including PNG snapshots. */
    @Override protected void layoutPlotChildren() {
        super.layoutPlotChildren();
        getPlotChildren().removeAll(annotations);
        annotations.clear();
        for (Series<String, Number> series : getData()) {
            for (Data<String, Number> item : series.getData()) {
                double value = item.getYValue().doubleValue();
                double x = getXAxis().getDisplayPosition(item.getXValue());
                double y = getYAxis().getDisplayPosition(item.getYValue());
                if (!Double.isFinite(x) || !Double.isFinite(y)) continue;
                Text label = new Text(value == 0 ? "0%" : value < 0.005 ? "<0,01%"
                        : String.format(Locale.forLanguageTag("ru"), "%.2f%%", value));
                label.getStyleClass().add("share-value");
                boolean insideBar = y < 30;
                if (insideBar) label.getStyleClass().add("share-value-inside");
                label.setManaged(false);
                label.setMouseTransparent(true);
                label.setAccessibleText(item.getXValue() + ": " + value + "%");
                annotations.add(label);
                Circle marker = new Circle(x, y, 4);
                marker.getStyleClass().add("share-marker");
                marker.setVisible(value > 0);
                marker.setManaged(false);
                marker.setMouseTransparent(true);
                annotations.add(marker);
                getPlotChildren().addAll(marker, label);
                label.applyCss();
                var bounds = label.getLayoutBounds();
                label.setX(x - bounds.getWidth() / 2);
                // Above the endpoint normally; below it at the upper edge of the plot.
                label.setY(insideBar ? y + bounds.getHeight() + 8 : y - 9);
            }
        }
    }
}
