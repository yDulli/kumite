package gg.kumite.paper.web;

import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.message.Message;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The preview images Discord and other sites show for a link (OpenGraph, 1200×630): dark, in the brand colors, with
 * faces, names and numbers. Drawn with Java2D and the bundled Inter font; if the server can't draw text (no font
 * support), the images are drawn without text rather than failing.
 */
final class OgImages {

    static final int WIDTH = 1200;
    static final int HEIGHT = 630;

    private static final Color BACKGROUND = new Color(0x0E0F11);
    private static final Color LINE = new Color(0x24252B);
    private static final Color CARD = new Color(0x1A1B1F);
    private static final Color RED = new Color(0xE5484D);
    private static final Color GOLD = new Color(0xF5C542);
    private static final Color WHITE = new Color(0xF2F2F2);
    private static final Color MUTED = new Color(0x8B8B8B);

    private final Avatars avatars;
    private final WebTexts texts;
    private final KumiteLogger log;
    private final Font bold;
    private final Font medium;

    OgImages(Avatars avatars, WebTexts texts, KumiteLogger log) {
        this.avatars = avatars;
        this.texts = texts;
        this.log = log;
        this.bold = font("og/InterDisplay-Bold.ttf");
        this.medium = font("og/Inter-Medium.ttf");
    }

    private Font font(String resource) {
        try (InputStream in = OgImages.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                log.warn("Web previews: " + resource + " is missing, previews are drawn without text");
                return null;
            }
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (IOException | FontFormatException | RuntimeException | Error e) {
            // Headless servers without any font support end up here: previews without text still work.
            log.warn("Web previews are drawn without text: " + e);
            return null;
        }
    }

    // ─── Images ───────────────────────────────────────────────────────────────

    byte[] server(WebModel.ServerInfo server) {
        return draw(server, graphics -> {
            text(graphics, bold, server.name(), 64, 300, 120, WHITE, WIDTH - 128);
            text(graphics, medium, texts.get(Message.WEB_IMAGE_TAGLINE), 64, 370, 40, MUTED, WIDTH - 128);
            int x = 64;
            for (WebModel.KitInfo kit : server.kits()) {
                int width = chip(graphics, kit.name(), x, 450, color(kit.color(), RED));
                x += width + 16;
                if (x > WIDTH - 200) {
                    break;
                }
            }
        });
    }

    byte[] player(WebModel.ServerInfo server, WebModel.PlayerProfile profile) {
        return draw(server, graphics -> {
            WebModel.KitStanding best = best(profile);
            Color accent = best != null && best.rating() != null && best.rating().belt() != null
                    ? color(best.rating().belt().color(), RED) : RED;
            face(graphics, UUID.fromString(profile.uuid()), 64, 160, 300, accent);
            int x = 420;
            text(graphics, bold, profile.name(), x, 250, 96, WHITE, WIDTH - x - 64);
            if (best != null) {
                WebModel.Rating rating = best.rating();
                String kit = server.kit(best.kit()).map(WebModel.KitInfo::name).orElse(best.kit());
                chip(graphics, rating.belt().name() + " · " + rating.rating() + " · " + kit, x, 290, accent);
            }
            stat(graphics, texts.get(Message.WEB_IMAGE_MATCHES), String.valueOf(profile.total().matches()), x, 470);
            stat(graphics, texts.get(Message.WEB_IMAGE_WINS), String.valueOf(profile.total().wins()), x + 250, 470);
            stat(graphics, texts.get(Message.WEB_IMAGE_WIN_RATE), profile.total().winRate() + "%", x + 500, 470);
        });
    }

    /** A clan: the leader's face, name, tag and place, rating, members and wars. */
    byte[] clan(WebModel.ServerInfo server, WebModel.ClanDetail detail) {
        return draw(server, graphics -> {
            WebModel.ClanSummary clan = detail.clan();
            face(graphics, UUID.fromString(clan.leader().uuid()), 64, 160, 300, RED);
            int x = 420;
            text(graphics, bold, clan.name(), x, 250, 88, WHITE, WIDTH - x - 64);
            chip(graphics, "[" + clan.tag() + "] · #" + clan.rank(), x, 290, RED);
            stat(graphics, texts.get(Message.WEB_IMAGE_RATING), String.valueOf(clan.rating()), x, 470);
            stat(graphics, texts.get(Message.WEB_IMAGE_MEMBERS), String.valueOf(clan.members()), x + 250, 470);
            stat(graphics, texts.get(Message.WEB_IMAGE_WARS), clan.wins() + "–" + clan.losses(), x + 500, 470);
        });
    }

    byte[] match(WebModel.ServerInfo server, WebModel.Match match, String mode) {
        return draw(server, graphics -> {
            WebModel.KitInfo kit = server.kit(match.kit()).orElse(new WebModel.KitInfo(match.kit(), match.kit(), null, false));
            Color kitColor = color(kit.color(), RED);
            int width = text(graphics, bold, kit.name(), 64, 200, 72, kitColor, 600);
            int x = 64 + width + 24;
            x += chip(graphics, mode, x, 152, MUTED) + 12;
            if (match.ranked()) {
                chip(graphics, texts.get(Message.WEB_IMAGE_RANKED), x, 152, GOLD);
            }
            List<List<WebModel.MatchPlayer>> teams = match.teams();
            if (teams.size() == 2) {
                side(graphics, teams.get(0), match.winnerTeam(), 64, false);
                side(graphics, teams.get(1), match.winnerTeam(), WIDTH - 64, true);
                text(graphics, bold, "VS", WIDTH / 2 - 40, 400, 72, MUTED, 120);
            } else {
                // Free for all and the like: the winner big, the others in a row.
                int col = 64;
                for (List<WebModel.MatchPlayer> team : teams) {
                    for (WebModel.MatchPlayer player : team) {
                        boolean winner = player.winner();
                        face(graphics, UUID.fromString(player.uuid()), col, 260, 150, winner ? GOLD : CARD.brighter());
                        text(graphics, medium, player.name(), col, 450, 28, winner ? GOLD : WHITE, 170);
                        col += 190;
                        if (col > WIDTH - 200) {
                            break;
                        }
                    }
                }
            }
            String footer = duration(match.durationMs()) + "  ·  " + match.arena();
            if (teams.size() == 2) {
                int footerWidth = Math.min(width(medium, footer, 28), 300);
                text(graphics, medium, footer, (WIDTH - footerWidth) / 2, 580, 28, MUTED, 300);
            } else {
                text(graphics, medium, footer, 64, HEIGHT - 50, 30, MUTED, WIDTH - 128);
            }
        });
    }

    /** Width and height of the player card (for signatures and posts). */
    static final int CARD_WIDTH = 1200;
    static final int CARD_HEIGHT = 400;

    /** A wide card of a player: face, name, best belt and rating, record – for forum signatures and posts. */
    byte[] card(WebModel.ServerInfo server, WebModel.PlayerProfile profile) {
        BufferedImage image = new BufferedImage(CARD_WIDTH, CARD_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            prepare(graphics);
            graphics.setColor(BACKGROUND);
            graphics.fillRect(0, 0, CARD_WIDTH, CARD_HEIGHT);
            graphics.setColor(LINE);
            graphics.setStroke(new BasicStroke(2f));
            graphics.draw(new RoundRectangle2D.Float(1, 1, CARD_WIDTH - 2, CARD_HEIGHT - 2, 12, 12));
            WebModel.KitStanding best = best(profile);
            Color accent = best != null ? color(best.rating().belt().color(), RED) : RED;
            graphics.setColor(accent);
            graphics.fillRect(0, 0, 8, CARD_HEIGHT);
            face(graphics, UUID.fromString(profile.uuid()), 60, 60, 280, accent);
            int x = 400;
            text(graphics, bold, profile.name(), x, 130, 80, WHITE, CARD_WIDTH - x - 60);
            if (best != null) {
                String kit = server.kit(best.kit()).map(WebModel.KitInfo::name).orElse(best.kit());
                chip(graphics, best.rating().belt().name() + " · " + best.rating().rating() + " · " + kit, x, 160, accent);
            }
            stat(graphics, texts.get(Message.WEB_IMAGE_MATCHES), String.valueOf(profile.total().matches()), x, 305);
            stat(graphics, texts.get(Message.WEB_IMAGE_WINS), String.valueOf(profile.total().wins()), x + 250, 305);
            stat(graphics, texts.get(Message.WEB_IMAGE_WIN_RATE), profile.total().winRate() + "%", x + 500, 305);
            if (medium != null) {
                graphics.setFont(medium.deriveFont(24f));
                graphics.setColor(MUTED);
                String brand = server.name();
                graphics.drawString(brand, CARD_WIDTH - 60 - graphics.getFontMetrics().stringWidth(brand), 60);
            }
        } catch (RuntimeException e) {
            log.debug(DebugCategory.WEB, () -> "Card drawn partly: " + e);
        } finally {
            graphics.dispose();
        }
        return Avatars.encode(image);
    }

    /** Two players against each other: faces, names and the record between them. */
    byte[] versus(WebModel.ServerInfo server, WebModel.Versus versus) {
        return draw(server, graphics -> {
            UUID first = UUID.fromString(versus.first().uuid());
            UUID second = UUID.fromString(versus.second().uuid());
            boolean firstLeads = versus.firstWins() > versus.secondWins();
            boolean secondLeads = versus.secondWins() > versus.firstWins();
            face(graphics, first, 64, 190, 220, firstLeads ? GOLD : new Color(0x2A2B31));
            face(graphics, second, WIDTH - 64 - 220, 190, 220, secondLeads ? GOLD : new Color(0x2A2B31));
            text(graphics, bold, versus.first().name(), 64, 480, 44, firstLeads ? GOLD : WHITE, 420);
            int nameWidth = Math.min(width(bold, versus.second().name(), 44), 420);
            text(graphics, bold, versus.second().name(), WIDTH - 64 - nameWidth, 480, 44, secondLeads ? GOLD : WHITE, 420);
            String record = versus.firstWins() + " – " + versus.secondWins();
            int recordWidth = Math.min(width(bold, record, 110), 400);
            text(graphics, bold, record, (WIDTH - recordWidth) / 2, 350, 110, WHITE, 400);
            String draws = texts.get(Message.WEB_IMAGE_VS_DRAWS, placeholder("draws", versus.draws()));
            int drawsWidth = Math.min(width(medium, draws, 28), 400);
            text(graphics, medium, draws, (WIDTH - drawsWidth) / 2, 410, 28, MUTED, 400);
        });
    }

    byte[] leaderboard(WebModel.ServerInfo server, WebModel.Leaderboard board) {
        return draw(server, graphics -> {
            WebModel.KitInfo kit = server.kit(board.kit()).orElse(new WebModel.KitInfo(board.kit(), board.kit(), null, false));
            text(graphics, bold, texts.get(Message.WEB_IMAGE_TOP, placeholder("kit", kit.name())), 64, 200, 80,
                    color(kit.color(), RED), WIDTH - 128);
            text(graphics, medium, board.season().name(), 64, 250, 32, MUTED, WIDTH - 128);
            int y = 300;
            for (WebModel.LeaderboardRow row : board.entries().stream().limit(3).toList()) {
                Color medal = row.position() == 1 ? GOLD : row.position() == 2 ? new Color(0xC9CED6) : new Color(0xCD7F32);
                text(graphics, bold, "#" + row.position(), 64, y + 72, 56, medal, 120);
                face(graphics, UUID.fromString(row.uuid()), 200, y, 90, medal);
                text(graphics, bold, row.name(), 320, y + 64, 52, WHITE, 520);
                String rating = String.valueOf(row.rating());
                text(graphics, bold, rating, WIDTH - 64 - width(bold, rating, 52), y + 64, 52,
                        row.belt() == null ? WHITE : color(row.belt().color(), WHITE), 300);
                y += 105;
            }
        });
    }

    // ─── Drawing ──────────────────────────────────────────────────────────────

    private interface Painter {
        void paint(Graphics2D graphics);
    }

    private byte[] draw(WebModel.ServerInfo server, Painter painter) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            prepare(graphics);
            graphics.setColor(BACKGROUND);
            graphics.fillRect(0, 0, WIDTH, HEIGHT);
            // Flat like the pages: a thin brand line at the top, the mark and the word, a line below the header.
            graphics.setColor(RED);
            graphics.fillRect(0, 0, WIDTH, 6);
            graphics.fill(new RoundRectangle2D.Float(64, 56, 32, 32, 6, 6));
            graphics.setColor(LINE);
            graphics.fillRect(64, 116, WIDTH - 128, 2);
            spaced(graphics, "KUMITE", 110, 84, 24);
            if (bold != null) {
                String name = server.name();
                Font font = medium.deriveFont(28f);
                graphics.setFont(font);
                graphics.setColor(MUTED);
                graphics.drawString(name, WIDTH - 64 - graphics.getFontMetrics().stringWidth(name), 82);
            }
            painter.paint(graphics);
        } catch (RuntimeException e) {
            log.debug(DebugCategory.WEB, () -> "Preview drawn partly: " + e);
        } finally {
            graphics.dispose();
        }
        return Avatars.encode(image);
    }

    private static void prepare(Graphics2D graphics) {
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    /** The brand word with wide letter spacing. */
    private void spaced(Graphics2D graphics, String text, int x, int y, int size) {
        if (bold == null) {
            return;
        }
        Font font = bold.deriveFont((float) size);
        graphics.setFont(font);
        FontMetrics metrics = graphics.getFontMetrics();
        graphics.setColor(WHITE);
        for (char letter : text.toCharArray()) {
            graphics.drawString(String.valueOf(letter), x, y);
            x += metrics.charWidth(letter) + size / 3;
        }
    }

    /** Text that shrinks until it fits {@code maxWidth}; returns its width. */
    private int text(Graphics2D graphics, Font base, String text, int x, int y, int size, Color color, int maxWidth) {
        if (base == null || text == null || text.isEmpty()) {
            return 0;
        }
        float points = size;
        Font font = base.deriveFont(points);
        graphics.setFont(font);
        while (graphics.getFontMetrics().stringWidth(text) > maxWidth && points > 14) {
            points -= 2;
            font = base.deriveFont(points);
            graphics.setFont(font);
        }
        graphics.setColor(color);
        graphics.drawString(text, x, y);
        return graphics.getFontMetrics().stringWidth(text);
    }

    private int width(Font base, String text, int size) {
        if (base == null) {
            return 0;
        }
        BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scratch.createGraphics();
        try {
            graphics.setFont(base.deriveFont((float) size));
            return graphics.getFontMetrics().stringWidth(text);
        } finally {
            graphics.dispose();
        }
    }

    /** A small label with a thin frame; returns its width. */
    private int chip(Graphics2D graphics, String text, int x, int y, Color color) {
        if (medium == null) {
            return 0;
        }
        Font font = medium.deriveFont(26f);
        graphics.setFont(font);
        int width = graphics.getFontMetrics().stringWidth(text) + 36;
        graphics.setColor(color);
        graphics.setStroke(new BasicStroke(2f));
        graphics.draw(new RoundRectangle2D.Float(x, y, width, 48, 8, 8));
        graphics.drawString(text, x + 18, y + 33);
        return width;
    }

    private void stat(Graphics2D graphics, String label, String value, int x, int y) {
        text(graphics, bold, value, x, y, 72, WHITE, 230);
        text(graphics, medium, label, x, y + 44, 24, MUTED, 230);
    }

    /** A face with slightly rounded corners and a thin colored frame. */
    private void face(Graphics2D graphics, UUID player, int x, int y, int size, Color ring) {
        BufferedImage face = avatars.image(player);
        graphics.setColor(ring);
        graphics.fill(new RoundRectangle2D.Float(x - 4, y - 4, size + 8, size + 8, 10, 10));
        Shape clip = graphics.getClip();
        graphics.setClip(new RoundRectangle2D.Float(x, y, size, size, 8, 8));
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        graphics.drawImage(face, x, y, size, size, null);
        graphics.setClip(clip);
    }

    /** One team of a 1v1 or team match: faces and names, the winners in gold. */
    private void side(Graphics2D graphics, List<WebModel.MatchPlayer> team, Integer winnerTeam, int edge, boolean right) {
        boolean won = !team.isEmpty() && winnerTeam != null && team.getFirst().team() == winnerTeam;
        int size = team.size() == 1 ? 200 : 120;
        int x = right ? edge - size : edge;
        for (WebModel.MatchPlayer player : team.stream().limit(3).toList()) {
            face(graphics, UUID.fromString(player.uuid()), x, 240, size, won ? GOLD : new Color(0x2A2B31));
            x += right ? -(size + 24) : size + 24;
        }
        String names = String.join(", ", team.stream().map(WebModel.MatchPlayer::name).toList());
        int nameWidth = Math.min(width(bold, names, 44), 440);
        int nameX = right ? edge - nameWidth : edge;
        text(graphics, bold, names, nameX, 510, 44, won ? GOLD : WHITE, 440);
        if (won || winnerTeam == null) {
            String label = texts.get(won ? Message.WEB_IMAGE_WINNER : Message.WEB_IMAGE_DRAW);
            int labelWidth = width(medium, label, 26) + 36;
            chip(graphics, label, right ? edge - labelWidth : edge, 540, won ? GOLD : MUTED);
        }
    }

    private static WebModel.KitStanding best(WebModel.PlayerProfile profile) {
        return profile.kits().stream()
                .filter(kit -> kit.rating() != null && kit.rating().placed() && kit.rating().belt() != null)
                .max(Comparator.comparingInt(kit -> kit.rating().rating()))
                .orElse(null);
    }

    static Color color(String hex, Color fallback) {
        if (hex == null || !hex.matches("#[0-9A-Fa-f]{6}")) {
            return fallback;
        }
        return new Color(Integer.parseInt(hex.substring(1), 16));
    }

    static String duration(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
