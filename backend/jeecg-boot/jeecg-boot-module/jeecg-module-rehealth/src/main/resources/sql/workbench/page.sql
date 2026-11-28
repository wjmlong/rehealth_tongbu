, filtered AS (SELECT * FROM facts WHERE (? IS NULL OR workflow=?)),
page_rows AS (SELECT * FROM filtered ORDER BY updated_at DESC,name,subject_ref LIMIT ? OFFSET ?)
SELECT totals.n, p.*, owner.realname, owner.depart_name,
       CASE WHEN a.id IS NOT NULL THEN a.title
            WHEN p.plan_id IS NOT NULL THEN COALESCE(NULLIF(item.title,''),NULLIF(p.title,''),p.summary)
            ELSE COALESCE(NULLIF(JSON_UNQUOTE(JSON_EXTRACT(legacy.response_json,'$.items[0].title')),''),
                          legacy.priority_intervention) END AS intervention_title,
       CASE WHEN a.id IS NOT NULL THEN a.due_at WHEN p.plan_id IS NOT NULL THEN item.due_at END AS scheduled_due,
       CASE WHEN a.id IS NULL AND p.plan_id IS NULL THEN
            JSON_UNQUOTE(JSON_EXTRACT(legacy.response_json,'$.items[0].due_at')) END AS legacy_due
FROM (SELECT COUNT(*) AS n FROM filtered) totals
LEFT JOIN page_rows p ON TRUE
LEFT JOIN LATERAL (
    SELECT u.realname,d.depart_name FROM rehealth_insurance_user_assignment a
    JOIN rehealth_insurance_enrollment e ON e.id=a.enrollment_id AND a.tenant_id=e.tenant_id
    LEFT JOIN sys_user u ON u.id=CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
    LEFT JOIN sys_user_depart ud ON ud.user_id=CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
    LEFT JOIN sys_depart d ON d.id=ud.dep_id AND d.tenant_id=a.tenant_id
    WHERE a.tenant_id=p.tenant_id AND e.subject_ref=p.subject_ref AND a.status='active' AND a.role_type='PRIMARY'
      AND e.enrollment_status='active' AND e.consent_status='granted' AND e.rehealth_user_id=p.user_id
      AND a.start_time<=CURRENT_TIMESTAMP AND (a.end_time IS NULL OR a.end_time>CURRENT_TIMESTAMP)
    ORDER BY a.start_time DESC,a.id,d.depart_name IS NULL,d.id LIMIT 1
) owner ON TRUE
LEFT JOIN LATERAL (
    SELECT id,title,due_at FROM rehealth_insurance_intervention_action WHERE tenant_id=p.tenant_id
    AND subject_ref=p.subject_ref AND status IN ('in_progress','pending')
    ORDER BY status='in_progress' DESC,updated_at DESC,id DESC LIMIT 1
) a ON TRUE
LEFT JOIN LATERAL (
    SELECT i.title,o.due_at FROM rehealth_care_plan_item i LEFT JOIN rehealth_care_plan_occurrence o
      ON o.tenant_id=i.tenant_id AND o.plan_item_id=i.id AND o.subject_ref=p.subject_ref
     AND o.status='scheduled' AND DATE(o.scheduled_at)=CURRENT_DATE
    WHERE i.tenant_id=p.tenant_id AND i.plan_id=p.plan_id AND i.revision_id=p.revision_id
    ORDER BY i.display_order,i.id,o.scheduled_at,o.id LIMIT 1
) item ON TRUE
LEFT JOIN LATERAL (
    SELECT ip.priority_intervention,ip.response_json FROM rehealth_insurance_plan_binding b
    LEFT JOIN rehealth_intervention_plan ip ON ip.user_id=p.user_id COLLATE utf8mb4_0900_ai_ci AND ip.plan_id=b.plan_id
    WHERE b.tenant_id=p.tenant_id AND b.subject_ref=p.subject_ref
    ORDER BY b.updated_at DESC,ip.generated_at DESC,b.id LIMIT 1
) legacy ON TRUE
ORDER BY p.updated_at DESC,p.name,p.subject_ref
