CREATE TABLE amendment_request_applications (
  amendment_request_id BIGINT NOT NULL,
  application_id BIGINT NOT NULL,
  PRIMARY KEY (amendment_request_id, application_id),
  CONSTRAINT fk_amendment_request_applications_request
    FOREIGN KEY (amendment_request_id) REFERENCES amendment_requests(id),
  CONSTRAINT fk_amendment_request_applications_application
    FOREIGN KEY (application_id) REFERENCES applications(id)
);

INSERT INTO amendment_request_applications (amendment_request_id, application_id)
SELECT id, application_id
FROM amendment_requests
WHERE application_id IS NOT NULL;
