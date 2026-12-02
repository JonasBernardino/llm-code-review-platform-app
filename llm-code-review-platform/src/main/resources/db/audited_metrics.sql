-- Métricas auditadas e reproduzíveis por execução.
-- Somente ELIGIBLE entra no cálculo; exclusões e itens pendentes são reportados.
WITH audit AS (
    SELECT DISTINCT ON (task, dataset_item_id)
           task, dataset_item_id, audit_status, audited_merged
      FROM experiment_dataset_label_audits
     WHERE audit_version = 'bors-audit-20261011'
     ORDER BY task, dataset_item_id, audited_at DESC
), classified AS (
    SELECT r.run_id, r.dataset_item_id, a.audit_status,
           CASE WHEN r.response_valid_json
                THEN (r.response_text::jsonb ->> 'is_merged')::boolean END AS prediction,
           a.audited_merged AS ground_truth
      FROM experiment_run_results r
      JOIN audit a ON a.task = r.task AND a.dataset_item_id = r.dataset_item_id
     WHERE r.task = 1
), eligible_results AS (
    SELECT * FROM classified WHERE audit_status = 'ELIGIBLE'
), metrics AS (
    SELECT run_id,
           COUNT(*) FILTER (WHERE prediction IS NOT NULL) AS valid_items,
           COUNT(*) FILTER (WHERE prediction IS NULL) AS invalid_items,
           COUNT(*) FILTER (WHERE prediction = true  AND ground_truth = true)  AS tp,
           COUNT(*) FILTER (WHERE prediction = true  AND ground_truth = false) AS fp,
           COUNT(*) FILTER (WHERE prediction = false AND ground_truth = false) AS tn,
           COUNT(*) FILTER (WHERE prediction = false AND ground_truth = true)  AS fn
      FROM eligible_results GROUP BY run_id
), audit_counts AS (
    SELECT COUNT(*) FILTER (WHERE task = 1 AND audit_status = 'ELIGIBLE') AS eligible_items,
           COUNT(*) FILTER (WHERE task = 1 AND audit_status = 'EXCLUDED') AS excluded_items,
           COUNT(*) FILTER (WHERE task = 1 AND audit_status = 'REVIEW_REQUIRED') AS review_required_items
      FROM audit
)
SELECT m.run_id, m.valid_items, m.invalid_items,
       ac.eligible_items AS audited_eligible_items,
       ac.excluded_items AS audited_excluded_items,
       ac.review_required_items AS audited_review_required_items,
       ROUND(100.0 * m.valid_items / NULLIF(ac.eligible_items, 0), 2) AS audited_coverage_pct,
       m.tp, m.fp, m.tn, m.fn,
       ROUND(100.0 * (m.tp + m.tn) / NULLIF(m.valid_items, 0), 2) AS accuracy_pct,
       ROUND(100.0 * m.tp / NULLIF(m.tp + m.fp, 0), 2) AS precision_pct,
       ROUND(100.0 * m.tp / NULLIF(m.tp + m.fn, 0), 2) AS recall_pct,
       ROUND(100.0 * (2.0 * m.tp) / NULLIF(2 * m.tp + m.fp + m.fn, 0), 2) AS f1_pct
  FROM metrics m CROSS JOIN audit_counts ac ORDER BY m.run_id;
