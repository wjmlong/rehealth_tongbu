WITH scoped AS (
    SELECT DISTINCT subject.tenant_id, subject.subject_ref, subject.rehealth_user_id AS user_id,
           profile.name, profile.age, profile.gender, profile.bmi
    /* authorized subject scope */
      AND (? IS NULL OR profile.name LIKE ?)
), facts AS (
    SELECT s.*, risk.risk_score, risk.risk_level, risk.is_mock AS risk_mock, risk.response_json,
           rhi.display_score AS rhi_score, rhi.data_confidence AS rhi_confidence,
           rdi.display_score AS rdi_score, rdi.data_confidence AS rdi_confidence,
           rdi.status AS rdi_status, rdi.is_mock AS rdi_mock, rdi.scored_on,
           CASE WHEN COALESCE(attr.is_mock,0)=0 AND attr.intervention_data_sufficient=1
                    AND attr.history_days >= attr.min_history_days AND attr.intervention_days >= ?
                    AND COALESCE(attr.individual_att, attr.trend_delta)<0 THEN 'improved'
                WHEN EXISTS (SELECT 1 FROM rehealth_insurance_intervention_action a
                             WHERE a.tenant_id=s.tenant_id AND a.subject_ref=s.subject_ref
                               AND a.status IN ('pending','in_progress'))
                  OR EXISTS (SELECT 1 FROM rehealth_insurance_intervention i
                             WHERE i.tenant_id=s.tenant_id AND i.subject_ref=s.subject_ref
                               AND i.status IN ('active','enrolled','in_progress')) THEN 'in_progress'
                WHEN COALESCE(risk.is_mock,0)=0 AND LOWER(TRIM(risk.risk_level)) IN ('high','very_high','severe')
                    THEN 'pending_action' ELSE 'pending_review' END AS workflow,
           IF(v.n>0 OR current_plan.id IS NOT NULL, IF(v.expected>0,v.completed,NULL), old.completed) AS completed,
           IF(v.n>0 OR current_plan.id IS NOT NULL, IF(v.expected>0,v.expected,NULL), old.expected) AS expected,
           current_plan.id AS plan_id, current_plan.revision_id, current_plan.title, current_plan.summary,
           NULLIF(GREATEST(IFNULL(risk.evaluated_at,'1000-01-01'), IFNULL(rhi.updated_at,'1000-01-01'),
                           IFNULL(rdi.updated_at,'1000-01-01'),
                           IFNULL(IF(v.n>0 OR current_plan.id IS NOT NULL,v.updated_at,old.updated_at),'1000-01-01')),
                  '1000-01-01') AS updated_at
    FROM scoped s
    LEFT JOIN LATERAL (SELECT risk_score,risk_level,is_mock,response_json,evaluated_at
                       FROM rehealth_cvd_risk_result WHERE user_id=s.user_id COLLATE utf8mb4_0900_ai_ci
                       ORDER BY evaluated_at DESC,id DESC LIMIT 1) risk ON TRUE
    LEFT JOIN LATERAL (SELECT display_score,data_confidence,updated_at FROM rehealth_rhi_daily_snapshot
                       WHERE user_id=s.user_id COLLATE utf8mb4_0900_ai_ci ORDER BY scored_on DESC LIMIT 1) rhi ON TRUE
    LEFT JOIN LATERAL (SELECT display_score,data_confidence,status,is_mock,scored_on,updated_at FROM rehealth_rdi_daily_snapshot
                       WHERE user_id=s.user_id COLLATE utf8mb4_0900_ai_ci ORDER BY scored_on DESC LIMIT 1) rdi ON TRUE
    LEFT JOIN LATERAL (SELECT is_mock,intervention_data_sufficient,history_days,min_history_days,
                              intervention_days,individual_att,trend_delta FROM rehealth_attribution_result
                       WHERE user_id=s.user_id COLLATE utf8mb4_0900_ai_ci ORDER BY created_at DESC,id DESC LIMIT 1) attr ON TRUE
    LEFT JOIN LATERAL (SELECT p.id,r.id AS revision_id,r.title,r.summary FROM rehealth_care_plan p
                       JOIN rehealth_care_plan_revision r ON r.tenant_id=p.tenant_id AND r.plan_id=p.id
                       WHERE p.tenant_id=s.tenant_id AND p.owner_type='insurance' AND p.status='active'
                         AND p.subject_ref=s.subject_ref AND p.rehealth_user_id=s.user_id AND r.status='published'
                         AND r.effective_from<=? AND (r.effective_to IS NULL OR r.effective_to>?)
                       ORDER BY r.effective_from DESC,r.revision_no DESC,p.updated_at DESC,p.id LIMIT 1) current_plan ON TRUE
    LEFT JOIN LATERAL (SELECT COUNT(*) AS n,
                         SUM(IF(e.feedback_type='not_applicable',0,COALESCE(i.scoring_weight,1)*COALESCE(e.score_value,0))) AS completed,
                         SUM(IF(e.feedback_type='not_applicable',0,COALESCE(i.scoring_weight,1))) AS expected,
                         MAX(COALESCE(e.occurred_at,o.due_at)) AS updated_at
                       FROM rehealth_care_plan_occurrence o
                       JOIN rehealth_care_plan p ON p.tenant_id=o.tenant_id AND p.id=o.plan_id AND p.owner_type='insurance'
                       JOIN rehealth_care_plan_item i ON i.tenant_id=o.tenant_id AND i.id=o.plan_item_id
                       LEFT JOIN rehealth_care_plan_execution e ON e.id=(
                           SELECT x.id FROM rehealth_care_plan_execution x WHERE x.tenant_id=o.tenant_id
                           AND x.occurrence_id=o.id ORDER BY x.occurred_at DESC,x.created_at DESC,x.id DESC LIMIT 1)
                       WHERE o.tenant_id=s.tenant_id AND o.subject_ref=s.subject_ref AND p.subject_ref=s.subject_ref
                         AND p.rehealth_user_id=s.user_id AND o.status='scheduled' AND o.scheduled_at>=? AND o.scheduled_at<?
                         AND (o.due_at<=? OR e.id IS NOT NULL)) v ON TRUE
    LEFT JOIN LATERAL (SELECT SUM(COALESCE(f.completed_count,f.adherence_score)) AS completed,
                              SUM(COALESCE(f.expected_count,IF(f.adherence_score IS NULL,0,1))) AS expected,
                              MAX(f.occurred_at) AS updated_at FROM rehealth_insurance_intervention_feedback f
                       JOIN rehealth_insurance_plan_binding b ON b.tenant_id=f.tenant_id AND b.id=f.binding_id AND b.status='active'
                       WHERE f.tenant_id=s.tenant_id AND f.subject_ref=s.subject_ref AND f.occurred_at>=?) old ON TRUE
)
