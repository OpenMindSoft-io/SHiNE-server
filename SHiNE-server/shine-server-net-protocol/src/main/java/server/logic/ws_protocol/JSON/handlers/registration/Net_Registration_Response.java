package server.logic.ws_protocol.JSON.handlers.registration;

import server.logic.ws_protocol.JSON.entyties.Net_Response;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonAnyGetter;

/** Значения результата помещаются на верхний уровень объекта перед стандартной WS-обёрткой. */
public final class Net_Registration_Response extends Net_Response {
    private Map<String, Object> values = Map.of();
    public void setValues(Map<String,Object> values) { this.values = Map.copyOf(values); }
    @JsonAnyGetter public Map<String,Object> getValues() { return values; }
}
