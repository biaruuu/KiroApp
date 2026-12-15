package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Title logo, score and age rating of an anime, from TMDB. Any part can be missing. */
public final class TmdbMeta {

    public static final TmdbMeta EMPTY = new TmdbMeta(null, 0.0, null, null, null, null);

    @Nullable private final String logoUrl;
    private final double rating;
    @Nullable private final String certification;
    @Nullable private final String posterUrl;
    @Nullable private final String cardPosterUrl;
    @Nullable private final String textlessCardUrl;

    public TmdbMeta(@Nullable String logoUrl, double rating, @Nullable String certification, @Nullable String posterUrl) {
        this(logoUrl, rating, certification, posterUrl, null);
    }

    public TmdbMeta(@Nullable String logoUrl, double rating, @Nullable String certification,
                    @Nullable String posterUrl, @Nullable String cardPosterUrl) {
        this(logoUrl, rating, certification, posterUrl, cardPosterUrl, null);
    }

    public TmdbMeta(@Nullable String logoUrl, double rating, @Nullable String certification,
                    @Nullable String posterUrl, @Nullable String cardPosterUrl, @Nullable String textlessCardUrl) {
        this.textlessCardUrl = textlessCardUrl;
        this.cardPosterUrl = cardPosterUrl;
        this.posterUrl = posterUrl;
        this.logoUrl = logoUrl;
        this.rating = rating;
        this.certification = certification;
    }

    /** Transparent PNG of the title artwork, or null. */
    @Nullable
    public String getLogoUrl() {
        return logoUrl;
    }

    /** Full-resolution poster, or null. */
    @Nullable
    public String getPosterUrl() {
        return posterUrl;
    }

    /** Best English poster (the show's title is drawn into it), medium size, or null. */
    @Nullable
    public String getCardPosterUrl() {
        return cardPosterUrl;
    }

    /** Best poster with no title drawn in (medium size), to put the title logo over, or null. */
    @Nullable
    public String getTextlessCardUrl() {
        return textlessCardUrl;
    }

    /** Community score out of 10 (0 when unknown). */
    public double getRating() {
        return rating;
    }

    /** Age rating such as "U/A 13+", or null. */
    @Nullable
    public String getCertification() {
        return certification;
    }

    @NonNull
    public String getRatingLabel() {
        return rating > 0 ? String.format(java.util.Locale.US, "%.1f", rating) : "";
    }
}
