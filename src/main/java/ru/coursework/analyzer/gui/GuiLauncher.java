package ru.coursework.analyzer.gui;

/** Starts JavaFX from an ordinary class, including from a classpath distribution. */
public final class GuiLauncher {
    /** Prevents instantiation. */
    private GuiLauncher() { }

    /** Starts the desktop interface.
     * @param args JavaFX application arguments
     */
    public static void main(String[] args) {
        AnalyzerApp.main(args);
    }
}
