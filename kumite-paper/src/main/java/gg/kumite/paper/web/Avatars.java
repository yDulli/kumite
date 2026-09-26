package gg.kumite.paper.web;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Player faces for the pages and previews: cut out of the skin (Mojang's texture server), cached for a few hours.
 * Players without a known skin (offline-mode servers) get a simple pixel face made from their UUID. Visitors' browsers
 * never talk to a third party.
 */
final class Avatars {

    static final int SIZE = 64;
    private static final Duration TTL = Duration.ofHours(6);
    private static final int MAX_CACHED = 2_000;
    private static final int MAX_SKIN_BYTES = 64 * 1024;
    /** Only Mojang's texture server – the URL comes from profile data and must not point anywhere else. */
    private static final Pattern TEXTURE_URL = Pattern.compile("https?://textures\\.minecraft\\.net/texture/[0-9a-f]{16,128}");

    private record Face(BufferedImage image, byte[] png, long loadedAt) {
    }

    private final WebData data;
    private final KumiteLogger log;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final Map<UUID, Face> faces = new ConcurrentHashMap<>();

    Avatars(WebData data, KumiteLogger log) {
        this.data = data;
        this.log = log;
    }

    /** The face as a PNG ({@value #SIZE}×{@value #SIZE}). */
    byte[] png(UUID player) {
        return face(player).png();
    }

    /** The face as an image ({@value #SIZE}×{@value #SIZE}), for the previews. */
    BufferedImage image(UUID player) {
        return face(player).image();
    }

    private Face face(UUID player) {
        Face cached = faces.get(player);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.loadedAt() < TTL.toMillis()) {
            return cached;
        }
        BufferedImage image = download(player).orElseGet(() -> placeholder(player));
        Face face = new Face(image, encode(image), now);
        if (faces.size() >= MAX_CACHED) {
            faces.clear();
        }
        faces.put(player, face);
        return face;
    }

    private Optional<BufferedImage> download(UUID player) {
        try {
            Optional<String> url = data.skinUrl(player);
            if (url.isEmpty() || !TEXTURE_URL.matcher(url.get()).matches()) {
                return Optional.empty();
            }
            HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(url.get()))
                    .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            byte[] body = response.body();
            if (response.statusCode() != 200 || body.length > MAX_SKIN_BYTES) {
                return Optional.empty();
            }
            BufferedImage skin = ImageIO.read(new ByteArrayInputStream(body));
            return skin == null || skin.getWidth() < 64 || skin.getHeight() < 32 ? Optional.empty()
                    : Optional.of(cropFace(skin));
        } catch (IOException | RuntimeException e) {
            log.debug(DebugCategory.WEB, () -> "No skin for " + player + ": " + e.getMessage());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** The face of a skin (8×8 at 8,8) with the hat layer (at 40,8) on top, scaled up with sharp pixels. */
    static BufferedImage cropFace(BufferedImage skin) {
        BufferedImage face = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = face.createGraphics();
        graphics.drawImage(skin, 0, 0, 8, 8, 8, 8, 16, 16, null);
        graphics.drawImage(skin, 0, 0, 8, 8, 40, 8, 48, 16, null);
        graphics.dispose();
        return scale(face);
    }

    private static final Color[] SKIN = {new Color(0xC68863), new Color(0xE0AC69), new Color(0x8D5524),
            new Color(0xF1C27D), new Color(0xB07A56)};
    private static final Color[] HAIR = {new Color(0x2B1B10), new Color(0x4A3020), new Color(0x1B1B1F),
            new Color(0x8A5A2B), new Color(0x5B2A86), new Color(0xB5452F)};

    /** A simple pixel face in colors taken from the UUID: the same player always looks the same. */
    static BufferedImage placeholder(UUID player) {
        long bits = player.getMostSignificantBits() ^ player.getLeastSignificantBits();
        Color skin = SKIN[Math.floorMod(bits, SKIN.length)];
        Color hair = HAIR[Math.floorMod(bits >>> 8, HAIR.length)];
        Color eyes = new Color(0x3B82F6 + Math.floorMod(bits >>> 16, 0x40));
        BufferedImage face = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                face.setRGB(x, y, (y < 2 || (y == 2 && (x == 0 || x == 7)) ? hair : skin).getRGB());
            }
        }
        face.setRGB(1, 4, Color.WHITE.getRGB());
        face.setRGB(2, 4, eyes.getRGB());
        face.setRGB(5, 4, eyes.getRGB());
        face.setRGB(6, 4, Color.WHITE.getRGB());
        Color mouth = skin.darker().darker();
        face.setRGB(3, 6, mouth.getRGB());
        face.setRGB(4, 6, mouth.getRGB());
        return scale(face);
    }

    private static BufferedImage scale(BufferedImage face) {
        BufferedImage scaled = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        graphics.drawImage(face, 0, 0, SIZE, SIZE, null);
        graphics.dispose();
        return scaled;
    }

    static byte[] encode(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
