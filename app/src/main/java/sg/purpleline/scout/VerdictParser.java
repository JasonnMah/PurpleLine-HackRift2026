package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Turns Gemini's JSON answer into a Verdict, failing towards caution. */
final class VerdictParser {
    static final int MAX_FLAGS = 4;
    private static final Set<String> FLAG_TYPES = Set.of("off_platform", "price_anomaly", "seller_credibility", "other");

    private VerdictParser() {
    }

    /** Pulls the model's text out of an Interactions API response body. */
    static String modelText(String responseBody) throws JSONException {
        JSONObject root = new JSONObject(responseBody);
        String direct = string(root, "output_text");
        if (!direct.isEmpty()) return direct;
        StringBuilder text = new StringBuilder();
        JSONArray steps = root.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null || !"model_output".equals(step.optString("type"))) continue;
                JSONArray content = step.optJSONArray("content");
                if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject part = content.optJSONObject(j);
                    if (part != null && "text".equals(part.optString("type"))) text.append(string(part, "text"));
                }
            }
        }
        if (text.length() == 0) throw new JSONException("The response has no model output");
        return text.toString();
    }

    static Verdict parse(String modelText) throws JSONException {
        JSONObject answer = new JSONObject(stripFences(modelText));
        Verdict.Level level = level(string(answer, "verdict"));

        List<Verdict.Flag> flags = new ArrayList<>();
        JSONArray found = answer.optJSONArray("red_flags");
        if (found != null) {
            for (int i = 0; i < found.length() && flags.size() < MAX_FLAGS; i++) {
                JSONObject flag = found.optJSONObject(i);
                if (flag == null) continue;
                String type = string(flag, "type").toLowerCase(Locale.ROOT);
                String evidence = clip(string(flag, "evidence"), 160);
                if (evidence.isEmpty()) continue;
                flags.add(new Verdict.Flag(FLAG_TYPES.contains(type) ? type : "other", evidence));
            }
        }
        // A green verdict that lists warning signs contradicts itself, so show caution instead.
        if (level == Verdict.Level.GREEN && !flags.isEmpty()) level = Verdict.Level.YELLOW;

        String headline = clip(string(answer, "headline"), 120);
        String reason = clip(string(answer, "reason"), 400);
        String nextStep = clip(string(answer, "next_step"), 240);
        return new Verdict(level,
                headline.isEmpty() ? Verdict.defaultHeadline(level) : headline,
                reason.isEmpty() ? "Scout couldn't explain this result." : reason,
                nextStep.isEmpty() ? Verdict.defaultNextStep(level) : nextStep,
                clip(string(answer, "family_message"), 600),
                flags, Verdict.Source.AI, "", 0);
    }

    private static Verdict.Level level(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "green": return Verdict.Level.GREEN;
            case "red": return Verdict.Level.RED;
            default: return Verdict.Level.YELLOW;
        }
    }

    private static String string(JSONObject object, String key) {
        if (!object.has(key) || object.isNull(key)) return "";
        Object value = object.opt(key);
        return value instanceof String ? ((String) value).trim() : "";
    }

    static String stripFences(String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        if (firstLine < 0 || lastFence <= firstLine) return trimmed;
        return trimmed.substring(firstLine + 1, lastFence).trim();
    }

    static String clip(String text, int max) {
        String single = text.replaceAll("\\s+", " ").trim();
        if (single.length() <= max) return single;
        return single.substring(0, max - 1).trim() + "…";
    }
}
