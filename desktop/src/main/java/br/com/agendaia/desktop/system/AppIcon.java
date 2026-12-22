package br.com.agendaia.desktop.system;

import javafx.scene.image.Image;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Ícone do app desenhado por código (calendário com uma faísca de IA), em qualquer tamanho.
 * {@link #main} gera o {@code .ico} usado pelo jpackage.
 */
public final class AppIcon {

    private static final Color ACCENT_TOP = new Color(0x6D5DFC);
    private static final Color ACCENT_BOTTOM = new Color(0x4F46E5);

    private AppIcon() {
    }

    public static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float s = size;

        // fundo arredondado em degradê
        g.setPaint(new GradientPaint(0, 0, ACCENT_TOP, 0, s, ACCENT_BOTTOM));
        g.fill(new RoundRectangle2D.Float(0, 0, s, s, s * 0.45f, s * 0.45f));

        // folha do calendário
        float pad = s * 0.2f;
        float top = s * 0.26f;
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(pad, top, s - 2 * pad, s - top - pad * 0.85f, s * 0.14f, s * 0.14f));
        g.setColor(new Color(0xE0E7FF));
        g.fill(new RoundRectangle2D.Float(pad, top, s - 2 * pad, s * 0.13f, s * 0.14f, s * 0.14f));
        g.fillRect(Math.round(pad), Math.round(top + s * 0.07f), Math.round(s - 2 * pad), Math.round(s * 0.06f));

        // argolas
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(Math.max(1f, s * 0.06f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(Math.round(s * 0.36f), Math.round(s * 0.17f), Math.round(s * 0.36f), Math.round(s * 0.31f));
        g.drawLine(Math.round(s * 0.64f), Math.round(s * 0.17f), Math.round(s * 0.64f), Math.round(s * 0.31f));

        // faísca (IA)
        g.setColor(ACCENT_BOTTOM);
        float cx = s * 0.5f;
        float cy = s * 0.6f;
        float r = s * 0.16f;
        Path2D.Float spark = new Path2D.Float();
        spark.moveTo(cx, cy - r);
        spark.quadTo(cx, cy, cx + r, cy);
        spark.quadTo(cx, cy, cx, cy + r);
        spark.quadTo(cx, cy, cx - r, cy);
        spark.quadTo(cx, cy, cx, cy - r);
        spark.closePath();
        g.fill(spark);
        g.dispose();
        return img;
    }

    public static byte[] png(int size) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(render(size), "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Image fx(int size) {
        return new Image(new ByteArrayInputStream(png(size)));
    }

    public static List<Image> fxIcons() {
        return List.of(fx(16), fx(32), fx(48), fx(64), fx(128), fx(256));
    }

    /** Grava um .ico com várias resoluções (PNG embutido, aceito desde o Windows Vista). */
    public static void writeIco(Path file) throws IOException {
        int[] sizes = {16, 24, 32, 48, 64, 128, 256};
        List<byte[]> images = new ArrayList<>();
        for (int size : sizes) {
            images.add(png(size));
        }
        ByteBuffer header = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        int offset = 6 + 16 * sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            // no formato .ico, largura/altura 0 significa 256 px
            byte dimension = (byte) (sizes[i] >= 256 ? 0 : sizes[i]);
            header.put(dimension).put(dimension)
                    .put((byte) 0).put((byte) 0)
                    .putShort((short) 1).putShort((short) 32)
                    .putInt(images.get(i).length).putInt(offset);
            offset += images.get(i).length;
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            out.write(header.array());
            for (byte[] image : images) {
                out.write(image);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        Path target = Path.of(args.length > 0 ? args[0] : "target/icon.ico");
        writeIco(target);
        System.out.println("Ícone gerado em " + target.toAbsolutePath());
    }
}
