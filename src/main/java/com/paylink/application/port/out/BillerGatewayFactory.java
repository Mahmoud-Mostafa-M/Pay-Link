package com.paylink.application.port.out;

import com.paylink.adapters.web.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Factory/registry that resolves the protocol adapter for a biller code. */
@Component
public class BillerGatewayFactory {
    private final Map<String, BillerGatewayPort> gateways;

    public BillerGatewayFactory(List<BillerGatewayPort> adapters) {
        this.gateways = adapters.stream().collect(Collectors.toUnmodifiableMap(
                adapter -> adapter.billerCode().toUpperCase(), Function.identity()));
    }

    public BillerGatewayPort forBiller(String billerCode) {
        BillerGatewayPort gateway = gateways.get(billerCode.toUpperCase());
        if (gateway == null) {
            throw new ResourceNotFoundException("No biller adapter registered for: " + billerCode);
        }
        return gateway;
    }
}
