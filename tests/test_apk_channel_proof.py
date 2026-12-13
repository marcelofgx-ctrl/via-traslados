import json
from pathlib import Path
import runpy
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[1]
proof = runpy.run_path(str(ROOT/'scripts/apk-channel-proof.py'))['proof']


class PrivateProof(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.addCleanup(self.db.close)
        self.db.row_factory = sqlite3.Row
        self.db.executescript("""
          CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT);
          CREATE TABLE staff_users(id TEXT PRIMARY KEY, role TEXT, status TEXT);
          INSERT INTO staff_users VALUES ('synthetic','admin','approved');
        """)
        self.row = json.loads((ROOT/'releases/android/ledger.json').read_text())['releases'][-1]
        if 'signingRun' not in self.row:
            self.row = json.loads((ROOT/'releases/android/ledger.json').read_text())['releases'][-2]
        r = self.row
        self.code, self.prev = r['code'], r['testedPreviousCode']
        self.general = dict(code=self.prev-2,sha256='0'*64)
        self.selector = dict(channel='founder', activeCode=self.general['code'],activeSha256=self.general['sha256'],
                             code=self.code,sha256=r['sha256'],**{'from':[self.prev,self.code]})
        self.entries, self.packages = {}, {}
        for n, v, sha, suffix in ((self.code, r['version'], r['sha256'], ''),
                (self.code+1, r['recoveryVersion'], r['recoverySha256'], '-recovery'+str(self.code+1))):
            name='via-traslados-conductor-v'+r['version'][2:].replace('.','')+suffix+'.apk'
            self.entries['driver_app_candidate:'+str(n)]=json.dumps(dict(code=n, version=v, sha256=sha, url='https://example.invalid/'+name, bytes=123))
            self.packages[name]=dict(sha=sha, size=123, private=True)

    def check(self):
        return proof(self.row, self.general, self.selector, self.packages, self.entries.get,
                     lambda q,p:self.db.execute(q,p).fetchall(), 'https://example.invalid/')

    def test_signals_are_separate_and_anonymous(self):
        self.assertFalse(any(self.check()['signals'].values()))
        self.db.executemany('INSERT INTO service_settings VALUES (?,?)', [
            ('driver_app_seen:synthetic',json.dumps(dict(code=self.prev))),
            ('driver_app_update:synthetic',json.dumps(dict(target=self.prev,hits=dict(download_verified=100))))])
        self.assertTrue(self.check()['signals']['prior_verified'])
        self.assertFalse(self.check()['signals']['detected'])
        self.db.execute("UPDATE service_settings SET setting_value=? WHERE setting_key LIKE 'driver_app_update:%'",
                        [json.dumps(dict(target=self.code,hits=dict(detected=101)))])
        self.assertTrue(self.check()['signals']['detected'])
        self.assertNotIn('synthetic', json.dumps(self.check()))
        self.db.execute("UPDATE staff_users SET role='driver'")
        self.assertFalse(self.check()['signals']['detected'])

    def test_only_tested_source_and_exact_recovery(self):
        self.selector['from'].insert(0, self.general['code'])
        with self.assertRaises(ValueError):
            self.check()
        self.selector.update(code=self.code+1,sha256=self.row['recoverySha256'],**{'from':[self.code,self.code+1]})
        self.assertEqual(self.check()['selected'], self.code+1)
        self.packages[list(self.packages)[1]]['sha']='0'*64
        with self.assertRaises(ValueError):
            self.check()

    def test_private_only_and_catalog_required(self):
        package = next(iter(self.packages.values()))
        for key,value in [('private',False),('size',1)]:
            original = package[key]
            package[key]=value
            with self.assertRaises(ValueError):
                self.check()
            package[key]=original
        self.entries.clear()
        with self.assertRaises(ValueError):
            self.check()
