"""Exercise the dispatch queries with disposable accounts and bookings."""
import pathlib
import re
import sqlite3

staff = pathlib.Path('backend/staff.js').read_text()
gate = pathlib.Path('scripts/v371-addon.js').read_text()
options = re.search(r'"(SELECT u.id,u.display_name,u.status,c.email_verified_at[^"\n]+ORDER BY u.display_name COLLATE NOCASE LIMIT 250)"', staff)[1]
lookup = re.search(r'"(SELECT u.id,c.email_verified_at,v.passenger_capacity[^"\n]+)"', staff)[1]
eligible = re.search(r'prepare\("(SELECT 1 AS ok WHERE EXISTS[^"]+)"\)', gate)[1]
insert = ''.join(re.findall(r'"([^"\n]+)"', staff[staff.index('const sql="INSERT INTO driver_assignments'):].split('const changed=',1)[0]))
db = sqlite3.connect(':memory:')
db.executescript("""
CREATE TABLE staff_users(id,role,status,display_name);
CREATE TABLE staff_contacts(staff_id,email_verified_at,phone);
CREATE TABLE driver_identity_profiles(staff_id,review_state,plate,make,model);
CREATE TABLE driver_operational_overrides(staff_id,enabled);
CREATE TABLE driver_vehicle_profiles(staff_id,license_plate,make,model,passenger_capacity,luggage_capacity);
CREATE TABLE bookings(id,status,trip_date,trip_time);
CREATE TABLE booking_routes(booking_id,duration_s);
CREATE TABLE driver_assignments(booking_id UNIQUE,driver_id,assigned_by,assigned_at);
INSERT INTO bookings VALUES('trip','confirmed','2026-12-03','10:00');
""")
for uid,role,status in [('a','admin','approved'),('d','driver','approved'),('b','admin','blocked'),('p','admin','pending'),('u','admin','approved')]:
    db.execute('INSERT INTO staff_users VALUES(?,?,?,?)',(uid,role,status,uid))
    db.execute('INSERT INTO staff_contacts VALUES(?,?,NULL)',(uid,None if uid=='u' else 1))
assert {row[0] for row in db.execute(options)} == {'a','d','u'}
assert db.execute(lookup,('a',)).fetchone()[:2] == ('a',1)
for uid in ['a','d','b','p','master']:
    assert bool(db.execute(eligible,(uid,uid)).fetchone()) == (uid=='a')
db.execute("INSERT INTO driver_operational_overrides VALUES('d',1)")
assert db.execute(eligible,('d','d')).fetchone()
for uid in ['b','p','u','master','a']:
    count=db.execute(insert,('trip',uid,'operator','trip','','trip',uid,uid,'trip',100,0,'')).rowcount
    assert count == int(uid=='a')
assert db.execute('SELECT driver_id FROM driver_assignments').fetchone()==('a',)
print('Admin listing, profile eligibility and atomic assignment verified on disposable SQLite')
