package br.com.agendaia.desktop;

import br.com.agendaia.core.model.Event;
import br.com.agendaia.desktop.data.EventRepository;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Ferramentas de desenvolvimento, ativadas só por propriedades de sistema:
 * {@code -Dagenda.demo=true} cria compromissos de exemplo num banco vazio e
 * {@code -Dagenda.snapshot=arquivo.png} salva uma captura da janela e encerra o app.
 */
final class DevTools {

    private DevTools() {
    }

    static void seedDemoIfRequested(EventRepository repo) {
        if (!Boolean.getBoolean("agenda.demo")) {
            return;
        }
        LocalDate today = LocalDate.now();
        if (!repo.between(today.minusDays(40), today.plusDays(40)).isEmpty()) {
            return;
        }
        repo.save(Event.create("Reunião com a empresa", today, LocalTime.of(14, 0), LocalTime.of(15, 0),
                "Sala 3", "Levar o relatório trimestral"));
        repo.save(Event.create("Academia", today, LocalTime.of(7, 30), null, null, null));
        repo.save(Event.create("Aniversário da Ana", today, null, null, null, null));
        repo.save(Event.create("Dentista", today.plusDays(2), LocalTime.of(9, 0), null, "Clínica Sorriso", null));
        repo.save(Event.create("Entrega do projeto", today.plusDays(6), LocalTime.of(18, 0), null, null, null));
        repo.save(Event.create("Almoço em família", today.minusDays(3), LocalTime.of(12, 0), null, null, null));
    }

    static String snapshotTarget() {
        String target = System.getProperty("agenda.snapshot");
        return target == null || target.isBlank() ? null : target;
    }

    static void snapshot(Scene scene, Path file) throws IOException {
        WritableImage image = scene.snapshot(null);
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ImageIO.write(out, "png", file.toFile());
    }
}
