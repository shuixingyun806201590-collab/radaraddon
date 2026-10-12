package com.yourname.radaraddon.client.bb;

import com.google.gson.JsonObject;
import org.joml.Vector3f;

import java.util.Locale;

public class BBKeyframe {
    public final BBAnimator.Channel channel;
    public final float time;
    public final String[] expressions;

    public BBKeyframe(JsonObject element) {
        this.channel = BBAnimator.Channel.valueOf(element.getAsJsonPrimitive("channel").getAsString().toUpperCase(Locale.ROOT));
        this.time = element.getAsJsonPrimitive("time").getAsFloat();
        this.expressions = new String[3];
        JsonObject point = element.getAsJsonArray("data_points").get(0).getAsJsonObject();
        this.expressions[0] = normalizeExpression(point.getAsJsonPrimitive("x").getAsString());
        this.expressions[1] = normalizeExpression(point.getAsJsonPrimitive("y").getAsString());
        this.expressions[2] = normalizeExpression(point.getAsJsonPrimitive("z").getAsString());
    }

    private static String normalizeExpression(String raw) {
        return raw.replace("variable.", "variable_").trim();
    }

    public Vector3f evaluate() {
        return new Vector3f(
                evaluateExpression(this.expressions[0]),
                evaluateExpression(this.expressions[1]),
                evaluateExpression(this.expressions[2])
        );
    }

    static float evaluateExpression(String expression) {
        if (expression == null || expression.isEmpty()) {
            return 0.0F;
        }
        return new ExprParser(expression).parse();
    }

    private static final class ExprParser {
        private final String input;
        private int pos;

        ExprParser(String input) {
            this.input = input;
        }

        float parse() {
            float value = parseExpression();
            skipWhitespace();
            return value;
        }

        private float parseExpression() {
            float value = parseTerm();
            while (true) {
                skipWhitespace();
                if (match('+')) {
                    value += parseTerm();
                } else if (match('-')) {
                    value -= parseTerm();
                } else {
                    return value;
                }
            }
        }

        private float parseTerm() {
            float value = parseUnary();
            while (true) {
                skipWhitespace();
                if (match('*')) {
                    value *= parseUnary();
                } else if (match('/')) {
                    float rhs = parseUnary();
                    value = rhs == 0.0F ? 0.0F : value / rhs;
                } else {
                    return value;
                }
            }
        }

        private float parseUnary() {
            skipWhitespace();
            if (match('-')) {
                return -parseUnary();
            }
            return parsePrimary();
        }

        private float parsePrimary() {
            skipWhitespace();
            if (match('(')) {
                float value = parseExpression();
                match(')');
                return value;
            }
            if (pos < input.length() && (Character.isDigit(input.charAt(pos)) || input.charAt(pos) == '.')) {
                return parseNumber();
            }
            return parseIdentifier();
        }

        private float parseNumber() {
            int start = pos;
            while (pos < input.length()) {
                char c = input.charAt(pos);
                if (Character.isDigit(c) || c == '.') {
                    pos++;
                } else {
                    break;
                }
            }
            return Float.parseFloat(input.substring(start, pos));
        }

        private float parseIdentifier() {
            int start = pos;
            while (pos < input.length()) {
                char c = input.charAt(pos);
                if (Character.isLetterOrDigit(c) || c == '_') {
                    pos++;
                } else {
                    break;
                }
            }
            if (start == pos) {
                return 0.0F;
            }
            String token = input.substring(start, pos);
            if (token.startsWith("variable_")) {
                return BBAnimationVariables.get(token.substring("variable_".length()));
            }
            return 0.0F;
        }

        private void skipWhitespace() {
            while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
                pos++;
            }
        }

        private boolean match(char expected) {
            skipWhitespace();
            if (pos < input.length() && input.charAt(pos) == expected) {
                pos++;
                return true;
            }
            return false;
        }
    }
}
