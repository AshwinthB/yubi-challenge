# Problem Statement 1 – High-Precision Bond Pricing Engine
- **Candidate Name:** Ashwinth B
- **Institution & Roll Identifier:** Anna University – College of Engineering, Guindy (CEG) | 2023103583
- **GitHub Repository:** [https://github.com/AshwinthB/yubi-challenge](https://github.com/AshwinthB/yubi-challenge)
- **Target Commit Hash:** `b3459cf1a7d573d3e2a7438ab5cd57a450105d1e`

## 1. Problem Definition
Develop a deterministic, high-throughput bond pricing engine supporting market data, bond conventions, day-count calculations, coupon schedules, cash flows, risk analytics, and price elasticity of demand. The engine must produce accurate, reproducible results across dynamic bond inputs and financial conventions.

## 2. Solution Approach with Use Case
The application supports two workflows:

- **Batch:** Processes bond, market, and demand CSV files, validates records, and generates pricing results, elasticity results, and execution summaries.
- **Interactive:** Allows users to enter bond details, submit pricing requests, compare two pricing kernels, and view future cash flows.

The reference kernel prioritizes numerical precision, while the optimized kernel targets computational efficiency. Their comparison provides an additional numerical validation mechanism.

## 3. User Interface Design
The React and TypeScript frontend provides a batch-results dashboard and an Interactive Pricing interface. Users enter bond terms, settlement dates, yields, and supported conventions. The interface displays both kernel results and backend-generated cash flows. All financial calculations remain in the Java backend.

## 4. System Architecture & Technical Approach
Built using Java 21, Spring Boot 3.4.4, Maven, React, TypeScript, and Docker Compose.

- **ReferenceKernel:** BigDecimal with DECIMAL128 precision.
- **OptimizedKernel:** Primitive double arithmetic with StrictMath.
- **Day counts:** ACT/360, ACT/365F, ACT/ACT ISDA, ACT/ACT ICMA, 30/360 US, and 30E/360.
- **Pricing and analytics:** Coupon schedules, accrued interest, clean/dirty prices, yield solving, duration, convexity, and DV01.
- **Market analytics:** Quote processing and demand elasticity estimation.

Financial calculations are separated from Spring Boot. Docker Compose coordinates batch processing, API health, and frontend startup.

## 5. Invariants, Concurrency & Edge Conditions
Tests verify dirty price = clean price + accrued interest, numerical kernel parity, schedule consistency, deterministic parallel execution, and bounded task submission. Edge cases include date boundaries, invalid currencies and frequencies, settlement validation, risk calculations, and unsupported inputs.

## 6. Empirical Benchmarks & Performance Metrics
Latest recorded test results:

- 159 Maven tests passed; zero failures, errors, or skips.
- 25 frontend tests passed.

Separately recorded heavy validation:

- 100,000 cases using seed `20261205` and a 70-digit Decimal oracle.
- 96,000 valid cases evaluated by both kernels; 4,000 invalid or unsupported cases rejected.
- Maximum ReferenceKernel error: `5.0e-11`.
- Maximum OptimizedKernel error: approximately `5.843e-10`.
- Maximum kernel difference: approximately `6e-10`.
- All valid-case comparisons within `1e-8`.

Docker measurements were separate: 158.6 seconds for a no-cache build and 19.2 seconds for subsequent startup. An uninterrupted clean-host run under three minutes remains unverified.

## 7. Trade-Off Analysis & Scalability Limits
BigDecimal prioritizes precision at higher computational cost; the optimized kernel improves efficiency but requires numerical validation. Parallel processing improves throughput but adds memory and coordination overhead. At 10× scale, likely bottlenecks include CSV parsing, cash-flow generation, memory allocation, and serialization. Proposed improvements include streaming, configurable chunks, reduced allocations, and partitioned processing.

## 8. AI Assistance Audit Log
**Tools:** ChatGPT (GPT-6) and GitHub Copilot in VS Code.

AI tools assisted with architecture, implementation, debugging, testing, and documentation.

**AI-assisted flaw and correction:** During Copilot-assisted development of Interactive Pricing, previous pricing results and cash flows remained visible after inputs changed. Review identified that input updates did not invalidate stored results. The correction clears both kernel results, the cash-flow schedule, and request-level errors when relevant inputs change. A regression test verifies that stale results disappear and updated results appear after resubmission.
