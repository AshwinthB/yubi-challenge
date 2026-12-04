package com.yubi.bondengine.pricing;

import com.yubi.bondengine.domain.PricingRequest;
import com.yubi.bondengine.domain.PricingResult;

public interface PricingKernel {
    PricingResult price(PricingRequest request);
}
