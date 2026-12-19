# GenHacks additions

See [the guided demo and calculation rules](README.md#what-the-numbers-mean) for the medication overview, refill alerts, surplus estimate and day-specific AI evidence.

# Scope by workflow

| Workflow | Available in this edition | Boundary |
|---|---|---|
| Intake | CameraX, system picker, PDF first page, rotation, edge trim, low-detail warning | No automated page boundary repair or freeform cropping |
| Reading | Bundled Latin OCR, line selection, original highlighted row, seven editable fields | One daily row at a time, no guaranteed multi-column grouping, automatic follow-up dates or handwriting |
| Discrepancies | Exact normalized name, edit-distance caution, missing names, old and new values, clarification PDF | No verified ingredient database. Review is at row level. No automatic discontinuation |
| Approval | Explicit confirmation, saved reviewed image and notes, schedule update | Existing onset and end dates need manual review. Replacement begins today. Use existing editor for non-daily and inventory-sensitive changes |
| Packaging | Selected line, name and strength comparison, matching batch/manufacturer labels, month-resolution expiry check | Never determines authenticity or safety |
| Prediction | In-memory per-profile fit, two synthetic patterns, historical comparison and cold-start condition | No stored weights, no clinical interpretation or autonomous intervention |
| Family | Existing profiles, phone dialer, companion view, recordings and local speech | Partial localization. Device speech packs, biometric hardware and microphone need device verification |
| Week | Seven dates, planned and logged events, stock projections, flagged window and entry links | No refills or consumption written by estimates |
| Demo | Separate application ID and explicit fictional seed, test alarm, OCR pages, reset | Use only synthetic data. Reset replaces database records in this edition |
| Privacy | Local processing, diagnostic permissions, private storage and explicit sharing | No optional cloud model. Not all local data is separately encrypted |
