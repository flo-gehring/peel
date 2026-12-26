package de.flogehring.peel.cli;

import com.fasterxml.jackson.databind.JsonNode;
import de.flogehring.peel.analysis.PeelAnalysis;
import de.flogehring.peel.core.eval.RequestBindings;
import de.flogehring.peel.core.values.None;
import de.flogehring.peel.core.values.Number;
import de.flogehring.peel.core.values.PeelValue;
import de.flogehring.peel.core.values.Primitives;

import java.util.ArrayList;
import java.util.LinkedHashMap;

final class JsonBindings {
    private JsonBindings() {}

    static RequestBindings from(JsonNode json) {
        if (json == null || !json.isObject()) {
            throw new IllegalArgumentException("Bindings must be a JSON object.");
        }
        var bindings = RequestBindings.builder();
        json.properties().forEach(entry -> {
            if (!PeelAnalysis.isIdentifier(entry.getKey())) {
                throw new IllegalArgumentException("Invalid binding name: " + entry.getKey());
            }
            bindings.put(entry.getKey(), toValue(entry.getValue()));
        });
        return bindings.build();
    }

    private static PeelValue toValue(JsonNode value) {
        return switch (value.getNodeType()) {
            case NULL -> None.NONE;
            case BOOLEAN -> PeelValue.bool(value.booleanValue());
            case STRING -> PeelValue.text(value.textValue());
            case NUMBER -> value.isIntegralNumber() && value.canConvertToInt()
                    ? PeelValue.integer(value.intValue())
                    : new Number.Decimal(value.decimalValue());
            case ARRAY -> {
                var items = new ArrayList<PeelValue>();
                value.forEach(item -> items.add(toValue(item)));
                yield PeelValue.list(items);
            }
            case OBJECT -> {
                var entries = new LinkedHashMap<Primitives, PeelValue>();
                value.properties().forEach(entry -> entries.put(PeelValue.text(entry.getKey()), toValue(entry.getValue())));
                yield PeelValue.Collection.peelMap(entries);
            }
            default -> throw new IllegalArgumentException("Unsupported JSON binding value.");
        };
    }
}
