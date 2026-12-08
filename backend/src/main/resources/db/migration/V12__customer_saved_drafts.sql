CREATE TABLE customer_saved_drafts (
    customer_id BIGINT PRIMARY KEY,
    incident_id BIGINT NOT NULL,
    CONSTRAINT fk_saved_draft_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_saved_draft_incident FOREIGN KEY (incident_id) REFERENCES incidents(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO customer_saved_drafts (customer_id, incident_id)
SELECT customer_id, incident_id
FROM (
    SELECT i.customer_id, i.id AS incident_id,
           ROW_NUMBER() OVER (PARTITION BY i.customer_id ORDER BY v.created_at DESC, v.id DESC) AS save_rank
    FROM incidents i
    JOIN applications a ON a.incident_id = i.id
    JOIN application_form_versions v ON v.application_id = a.id
    WHERE i.status = 'DRAFT' AND a.status = 'DRAFT' AND v.version_type = 'DRAFT'
) saved_forms
WHERE save_rank = 1;
