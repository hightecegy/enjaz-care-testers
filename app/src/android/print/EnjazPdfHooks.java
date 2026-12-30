package android.print;

/**
 * Creates the framework's print callbacks (their constructors are package private),
 * so the app can render its WebView into a PDF file without the print dialog.
 */
public final class EnjazPdfHooks {

    private EnjazPdfHooks() {}

    public interface LayoutDone {
        void onLayout(PrintDocumentInfo info);
        void onLayoutError(String message);
    }

    public interface WriteDone {
        void onWritten(PageRange[] pages);
        void onWriteError(String message);
    }

    public static PrintDocumentAdapter.LayoutResultCallback layout(final LayoutDone done) {
        return new PrintDocumentAdapter.LayoutResultCallback() {
            @Override
            public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                done.onLayout(info);
            }

            @Override
            public void onLayoutFailed(CharSequence error) {
                done.onLayoutError(String.valueOf(error));
            }

            @Override
            public void onLayoutCancelled() {
                done.onLayoutError("cancelled");
            }
        };
    }

    public static PrintDocumentAdapter.WriteResultCallback write(final WriteDone done) {
        return new PrintDocumentAdapter.WriteResultCallback() {
            @Override
            public void onWriteFinished(PageRange[] pages) {
                done.onWritten(pages);
            }

            @Override
            public void onWriteFailed(CharSequence error) {
                done.onWriteError(String.valueOf(error));
            }

            @Override
            public void onWriteCancelled() {
                done.onWriteError("cancelled");
            }
        };
    }
}
