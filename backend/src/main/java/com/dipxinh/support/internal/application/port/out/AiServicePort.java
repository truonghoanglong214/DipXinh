package com.dipxinh.support.internal.application.port.out;

import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsRequest;
import com.dipxinh.support.internal.application.dto.AiClientDtos.ShopInsightsResult;
import com.dipxinh.support.internal.application.dto.AiClientDtos.TriageRequest;
import com.dipxinh.support.internal.domain.AiTriageResult;

public interface AiServicePort {
    boolean isEnabled();

    AiTriageResult triageTicket(TriageRequest request);

    ShopInsightsResult generateShopInsights(ShopInsightsRequest request);
}
