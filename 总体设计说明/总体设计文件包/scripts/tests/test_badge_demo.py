import datetime as dt
import importlib.util
import io
import json
import tempfile
import unittest
from pathlib import Path
from contextlib import redirect_stdout
from unittest.mock import patch

spec=importlib.util.spec_from_file_location('demo',Path(__file__).resolve().parents[1]/'badge_demo.py')
d=importlib.util.module_from_spec(spec);spec.loader.exec_module(d)
TODAY=dt.date(2026,12,13)
BASE=dict(run_id='20261213-abcd1234',username='badge_demo_20261213_abcd1234',user_id=900001,class_id=900002,task_id=123,subject_id=1,as_of='2026-12-13',phase='prepare')

class DemoTests(unittest.TestCase):
 def test_fixture_day_dates_and_owner(self):
  s=d.insert_day(BASE,TODAY-dt.timedelta(days=7))
  self.assertIn("'2026-12-06'",s);self.assertIn("'2026-12-06 01:00:00.000'",s)
  self.assertIn("1500000,'COMPLETED'",s);self.assertNotIn('badge_award',s)
 def run_stage(self,phase,action,snap):
  tmp=tempfile.TemporaryDirectory();self.addCleanup(tmp.cleanup)
  path=Path(tmp.name)/'state.json';state={**BASE,'phase':phase};d.save(path,state)
  statements=[]
  with patch.object(d,'check_owner'),patch.object(d,'snapshot',return_value=snap),patch.object(d,'sql',side_effect=lambda p,s:statements.append(s)),patch.object(d,'rows',return_value=[{'days':7}]),redirect_stdout(io.StringIO()):
   d.advance(Path(tmp.name),path,action,TODAY)
  return statements,json.loads(path.read_text())
 def test_award_adds_missing_oldest_day_no_direct_award(self):
  statements,state=self.run_stage('prepare','award',{'current_days':6,'awards':0})
  self.assertEqual(state['phase'],'award');self.assertIn("'2026-12-06'",statements[0]);self.assertNotIn('INSERT INTO badge_award',statements[0])
 def test_break_only_demo_owner_shift_two_days_no_award_delete(self):
  statements,state=self.run_stage('award','break',{'current_days':7,'awards':1})
  s=statements[0];self.assertIn('UPDATE badge_streak',s);self.assertIn('INTERVAL 2 DAY',s)
  self.assertNotIn('DELETE',s);self.assertNotIn('UPDATE badge_award',s)
  for line in s.split(';'):
   if 'UPDATE ' in line:self.assertTrue('user_id=900001' in line)
 def test_restart_gap_and_new_day(self):
  statements,state=self.run_stage('break','restart',{'current_days':0,'awards':1})
  self.assertEqual(state['phase'],'restart');self.assertIn("'2026-12-12'",statements[0])
  old_last=TODAY-dt.timedelta(days=3);new=TODAY-dt.timedelta(days=1)
  self.assertEqual((new-old_last).days,2)
 def test_previous_stage_must_be_verified(self):
  with self.assertRaises(RuntimeError):self.run_stage('prepare','award',{'current_days':0,'awards':0})
 def test_repeated_stage_does_not_mutate_again(self):
  statements,state=self.run_stage('break','break',{'current_days':7,'awards':1})
  self.assertEqual(statements,[])
 def test_event_fresh_stage_keys_and_date(self):
  out=io.StringIO()
  with redirect_stdout(out):d.show_event({**BASE,'phase':'award'})
  s=out.getvalue();self.assertIn('badge-demo:20261213-abcd1234:award',s);self.assertIn('2026-12-13',s);self.assertIn('SCHEDULED',s)
 def test_rejects_cross_day(self):
  with tempfile.TemporaryDirectory() as tmp:
   path=Path(tmp)/'state.json';d.save(path,BASE)
   with self.assertRaises(RuntimeError):d.advance(Path(tmp),path,'award',TODAY+dt.timedelta(days=1))

if __name__=='__main__':unittest.main()
