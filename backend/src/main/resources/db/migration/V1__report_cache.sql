-- Raw Warcraft Logs data, stored as JSON: we only ever look it up by key, never query inside it.
-- (code, end_time) identifies an immutable version of a report, see ReportStore.

CREATE TABLE report (
    code       VARCHAR(64)              NOT NULL PRIMARY KEY,
    end_time   BIGINT                   NOT NULL,
    payload    CLOB                     NOT NULL,
    fetched_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE fight_deaths (
    report_code     VARCHAR(64)              NOT NULL,
    fight_id        INT                      NOT NULL,
    report_end_time BIGINT                   NOT NULL,
    payload         CLOB                     NOT NULL,
    fetched_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (report_code, fight_id)
);
