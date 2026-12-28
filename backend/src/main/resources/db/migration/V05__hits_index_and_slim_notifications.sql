-- hits are always looked up per link, newest first
create index if not exists hits_link_id_created_at_idx on hits (link_id, created_at desc);

-- pg_notify payloads are limited to 8000 bytes and a failing notify aborts the statement that
-- triggered it, so only identifiers are published instead of whole rows.
CREATE OR REPLACE FUNCTION notify_links_event() RETURNS TRIGGER AS
$$
BEGIN
    perform pg_notify(
            'link_event_notification',
            json_build_object('type', tg_op, 'table', 'links', 'id', coalesce(new.id, old.id))::text
            );
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

-- a recorded hit is announced as well, so that open admin consoles can refresh
CREATE OR REPLACE FUNCTION notify_hits_event() RETURNS TRIGGER AS
$$
BEGIN
    perform pg_notify(
            'link_event_notification',
            json_build_object('type', tg_op, 'table', 'hits', 'id', new.link_id)::text
            );
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS notify_hit_event ON hits;

CREATE TRIGGER notify_hit_event
    AFTER INSERT
    ON hits
    FOR EACH ROW
EXECUTE PROCEDURE notify_hits_event();
