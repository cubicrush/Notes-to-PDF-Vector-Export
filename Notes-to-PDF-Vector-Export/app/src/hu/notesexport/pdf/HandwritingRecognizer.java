package hu.notesexport.pdf;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions;
import com.google.mlkit.vision.digitalink.recognition.Ink;
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext;
import com.google.mlkit.vision.digitalink.recognition.WritingArea;
import org.json.JSONArray;
import java.util.concurrent.TimeUnit;

/** Called from the WebView bridge thread, never the main/UI thread. */
final class HandwritingRecognizer implements AutoCloseable {
    private DigitalInkRecognizer client;
    private String currentLanguage;

    synchronized boolean prepare(String language) {
        if (!"hu".equals(language) && !"en-US".equals(language)) return false;
        if (client != null && language.equals(currentLanguage)) return true;
        close();
        try {
            DigitalInkRecognitionModelIdentifier id =
                    DigitalInkRecognitionModelIdentifier.fromLanguageTag(language);
            if (id == null) return false;
            DigitalInkRecognitionModel model = DigitalInkRecognitionModel.builder(id).build();
            RemoteModelManager manager = RemoteModelManager.getInstance();
            if (!Tasks.await(manager.isModelDownloaded(model), 10, TimeUnit.SECONDS)) {
                Tasks.await(manager.download(model, new DownloadConditions.Builder().build()),
                        120, TimeUnit.SECONDS);
            }
            client = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build());
            currentLanguage = language;
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) { return false; }
    }

    synchronized String recognize(String data, float width, float height) {
        if (client == null || data == null || data.length() > 2000000) return "";
        try {
            JSONArray strokes = new JSONArray(data);
            if (strokes.length() > 1000) return "";
            Ink.Builder ink = Ink.builder();
            int total = 0;
            for (int i = 0; i < strokes.length(); i++) {
                JSONArray points = strokes.getJSONArray(i);
                if (points.length() == 0) continue;
                total += points.length();
                if (total > 20000) return "";
                Ink.Stroke.Builder stroke = Ink.Stroke.builder();
                for (int j = 0; j < points.length(); j++) {
                    JSONArray p = points.getJSONArray(j);
                    float x = (float) p.getDouble(0), y = (float) p.getDouble(1);
                    if (Float.isNaN(x) || Float.isInfinite(x) || Float.isNaN(y) || Float.isInfinite(y)) return "";
                    if (p.length() >= 3) stroke.addPoint(Ink.Point.create(x, y, p.getLong(2)));
                    else stroke.addPoint(Ink.Point.create(x, y));
                }
                ink.addStroke(stroke.build());
            }
            if (total == 0) return "";
            if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) return "";
            RecognitionContext context = RecognitionContext.builder()
                    .setWritingArea(new WritingArea(width, height)).build();
            return Tasks.await(client.recognize(ink.build(), context), 15, TimeUnit.SECONDS)
                    .getCandidates().stream().findFirst().map(candidate -> candidate.getText()).orElse("");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) { /* Original vector export remains available. */ }
        return "";
    }

    @Override public synchronized void close() {
        if (client != null) client.close();
        client = null;
        currentLanguage = null;
    }
}
