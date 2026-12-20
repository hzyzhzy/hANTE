package cn.zbx1425.mtrsteamloco.util;

import cn.zbx1425.mtrsteamloco.Main;
import mtr.data.TrainType;

import java.util.Locale;

/**
 * Parses MTR34-compatible bogie placement suffixes from the train's base type, e.g.
 * {@code train_9_2_ante:bp1=-3_ante:bp2=3}. Without explicit suffixes the original MTR
 * pose calculation is left untouched, so existing trains behave exactly as before.
 */
public class CustomTrainType {
    private static final String BOGIE_POSITION_1 = "ante:bp1=";
    private static final String BOGIE_POSITION_2 = "ante:bp2=";

    private double bogiePosition1;
    private double bogiePosition2;
    private boolean explicitBogieConfig;

    public double getBogiePosition1() {
        return bogiePosition1;
    }

    public double getBogiePosition2() {
        return bogiePosition2;
    }

    public boolean hasExplicitBogieConfig() {
        return explicitBogieConfig;
    }

    public static CustomTrainType parse(String type) {
        final String base = type == null ? "" : type;
        int spacing;
        try {
            spacing = TrainType.getSpacing(base);
        } catch (Throwable t) {
            spacing = 2;
        }
        final double halfLength = spacing / 2.0;
        final CustomTrainType result = new CustomTrainType();
        result.bogiePosition1 = -halfLength;
        result.bogiePosition2 = halfLength;

        boolean hasBp1 = false, hasBp2 = false;
        for (String part : base.split("_")) {
            final String token = part.toLowerCase(Locale.ROOT);
            try {
                if (token.startsWith(BOGIE_POSITION_1)) {
                    final double v = Double.parseDouble(token.substring(BOGIE_POSITION_1.length()));
                    if (Double.isFinite(v)) {
                        result.bogiePosition1 = v;
                        hasBp1 = true;
                    }
                } else if (token.startsWith(BOGIE_POSITION_2)) {
                    final double v = Double.parseDouble(token.substring(BOGIE_POSITION_2.length()));
                    if (Double.isFinite(v)) {
                        result.bogiePosition2 = v;
                        hasBp2 = true;
                    }
                }
            } catch (NumberFormatException ex) {
                Main.LOGGER.warn("[hANTE] Ignoring invalid bogie position token '{}' in train base type '{}'", part, base);
            }
        }
        // The bogies must have a deterministic front-to-back order. If a pack writes an
        // invalid pair, keep the original endpoints rather than producing a broken train.
        if (!(result.bogiePosition1 < result.bogiePosition2) || (hasBp1 && Math.abs(result.bogiePosition1) > spacing * 4.0)
                || (hasBp2 && Math.abs(result.bogiePosition2) > spacing * 4.0)) {
            Main.LOGGER.warn("[hANTE] Invalid bogie positions ({}, {}) in train base type '{}'; using defaults",
                    result.bogiePosition1, result.bogiePosition2, base);
            result.bogiePosition1 = -halfLength;
            result.bogiePosition2 = halfLength;
            result.explicitBogieConfig = false;
        } else {
            result.explicitBogieConfig = hasBp1 || hasBp2;
        }
        return result;
    }
}
