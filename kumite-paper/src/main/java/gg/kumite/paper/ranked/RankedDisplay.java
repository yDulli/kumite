package gg.kumite.paper.ranked;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.OptionalInt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

/**
 * How ranks look in messages and menus: the belt in its color, the Dan rank and the placement progress.
 */
public final class RankedDisplay {

    private final MessageService messages;
    private final RatingService ratings;

    public RankedDisplay(MessageService messages, RatingService ratings) {
        this.messages = messages;
        this.ratings = ratings;
    }

    /** The belt name in its color, e.g. "Orange Belt". */
    public Component belt(Belt belt) {
        TextColor color = TextColor.fromHexString(belt.color());
        return messages.render(Message.RANKED_BELT, component("belt", Component.text(belt.name(), color)));
    }

    /**
     * A player's standing: belt (with Dan rank) and rating once placed, otherwise the placement progress.
     *
     * @param position leaderboard position if known
     */
    public Component standing(PlayerRating rating, OptionalInt position) {
        int placements = placements();
        if (!rating.isPlaced()) {
            return messages.render(Message.RANKED_STANDING_PLACEMENT,
                    placeholder("done", placements - rating.placementsLeft()), placeholder("total", placements));
        }
        Component belt = belt(ratings.belt(rating));
        OptionalInt dan = position.isPresent() ? ratings.belts().dan(position.getAsInt()) : OptionalInt.empty();
        if (dan.isPresent()) {
            return messages.render(Message.RANKED_STANDING_DAN, component("belt", belt),
                    placeholder("dan", dan.getAsInt()), placeholder("rating", rating.displayRating()));
        }
        return messages.render(Message.RANKED_STANDING, component("belt", belt),
                placeholder("rating", rating.displayRating()));
    }

    /** The standing of someone who never played ranked in a kit this season. */
    public PlayerRating newPlayer() {
        return ratings.fresh();
    }

    /** Number of placement games per season. */
    public int placements() {
        return ratings.placements();
    }
}
