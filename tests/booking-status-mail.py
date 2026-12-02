import pathlib,sqlite3,runpy
root=pathlib.Path(__file__).resolve().parents[1]
fixture=runpy.run_path(str(root/'scripts/v29-dispatch-sql-test.py'))
db=fixture['setup']()
for path in ['013_trip_notices.sql','015_trip_status_mail.sql']:
 db.executescript((root/'backend/migrations'/path).read_text())
db.execute("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES('trip_status_gmail','1',unixepoch(),'test')")
db.execute("UPDATE service_settings SET setting_value='1' WHERE setting_key='via_trip_notices_enabled'")
db.execute("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash) VALUES('VIA-MAIL','Test','000','test@example.invalid','A','B','2026-12-08','12:00',1,0,'hash')")
def queued():return db.execute("SELECT kind,audience FROM trip_status_mail WHERE booking_id='VIA-MAIL' ORDER BY id").fetchall()
expected=[('requested','passenger')]
assert queued()==expected
fixture['quote'](db,'VIA-MAIL','owner',1320)
for state in ['quoted','accepted','confirmed','en_route','arrived','in_progress','completed']:
 db.execute("UPDATE bookings SET status=? WHERE id='VIA-MAIL'",(state,))
 expected.extend([(state,'passenger'),(state,'driver')])
 assert queued()==expected,(state,queued())
assert not db.execute('SELECT id FROM via_trip_notice_outbox').fetchall()
db.execute("INSERT INTO driver_assignments(booking_id,driver_id,assigned_by) VALUES('VIA-TWO','owner','owner')")
db.execute("UPDATE bookings SET status='cancelled' WHERE id='VIA-TWO'")
assert db.execute("SELECT kind,audience FROM trip_status_mail WHERE booking_id='VIA-TWO' ORDER BY id").fetchall()==[('assigned','driver'),('cancelled','passenger'),('cancelled','driver')]
print('Verified initial request, assignment, every state, both audiences and duplicate suppression')
