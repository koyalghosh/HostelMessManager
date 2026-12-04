-- HostelMessManager triggers (PostgreSQL)
-- Hidden occupancy maintenance: Java MUST NOT manually update rooms.current_occupancy.

CREATE OR REPLACE FUNCTION fn_update_room_occupancy()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        UPDATE rooms
           SET current_occupancy = current_occupancy + 1
         WHERE room_id = NEW.room_id;
        RETURN NEW;
    ELSIF TG_OP = 'DELETE' THEN
        UPDATE rooms
           SET current_occupancy = GREATEST(current_occupancy - 1, 0)
         WHERE room_id = OLD.room_id;
        RETURN OLD;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_update_room_occupancy ON room_allocations;

CREATE TRIGGER trg_update_room_occupancy
AFTER INSERT OR DELETE ON room_allocations
FOR EACH ROW
EXECUTE PROCEDURE fn_update_room_occupancy();
