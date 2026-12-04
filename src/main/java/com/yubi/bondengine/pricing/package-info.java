/**
 * Periodic coupon-yield street pricing.
 *
 * <p>Let {@code m} be the coupon frequency (for zero-coupon bonds, the configured
 * {@code zero.compounding.frequency}), {@code x = 1 + y / m}, and {@code w = DSC / E}
 * from the shared {@code CouponPeriodCounter}. The dirty price is the sum of each
 * future cash flow divided by {@code x^(periodOffset + w)}, where {@code periodOffset}
 * is counted on the coupon/notional period grid, never from a year fraction. Clean
 * price is dirty price minus accrued interest.</p>
 *
 * <p>This matches LibreOffice/Excel {@code PRICE} when more than one coupon period remains.
 * When exactly one period remains, {@code PRICE} uses simple interest; this engine does
 * not implement that special case and retains periodic compounding.</p>
 */
package com.yubi.bondengine.pricing;
