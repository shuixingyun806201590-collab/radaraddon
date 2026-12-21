package com.yourname.radaraddon.shipyard;

/** 蓝图上传审查类型。必须独立顶层类，禁止 {@code BlueprintImportAuditEntry$Kind}。 */
public enum BlueprintImportAuditKind {
    REJECT, DEPLOY, PRODUCTION
}
