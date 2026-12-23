package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class ObjectMapperHolder {
    private final ObjectMapper mapper = new ObjectMapper();
    public ObjectMapper mapper() { return mapper; }
}
