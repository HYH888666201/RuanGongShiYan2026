import base64
import importlib.util
import json
import os
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT=Path(__file__).resolve().parents[1]
def load(name,folder):
    spec=importlib.util.spec_from_file_location(name,ROOT/folder/'handler.py')
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);return module
ratio=load('subject_ratio','subject-ratio');badge=load('badge_check','badge-check')
class Context:
    def getRequestID(self):return 'platform-unit-test-id'
class HandlersTest(unittest.TestCase):
    def payload(self):return {'requestId':'test','from':'2026-12-01','to':'2026-12-07','totalMinutes':150,'subjects':[{'subjectId':1,'subjectName':'数学','minutes':100},{'subjectId':2,'subjectName':'英语','minutes':50}]}
    def http(self,payload=None,encoded=False,token='Bearer unit-test-token'):
        body=json.dumps(payload or self.payload(),ensure_ascii=False)
        if encoded:body=base64.b64encode(body.encode()).decode()
        return {'httpMethod':'POST','headers':{'authorization':token},'body':body,'isBase64Encoded':encoded}
    def test_rounding_and_platform_id(self):
        result=ratio.handler(self.payload(),Context())
        self.assertEqual(result['cloudRequestId'],'platform-unit-test-id')
        self.assertEqual([r['ratioPercent'] for r in result['ratios']],['66.67','33.33'])
    def test_empty(self):
        p=self.payload();p.update(totalMinutes=0,subjects=[])
        self.assertEqual(ratio.handler(p,Context())['status'],'EMPTY')
    def test_local_id_is_explicitly_local(self):
        self.assertTrue(ratio.handler(self.payload())['cloudRequestId'].startswith('local-'))
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':'unit-test-token'})
    def test_http_json(self):
        r=ratio.handler(self.http(),Context());self.assertEqual(r['statusCode'],200)
        self.assertFalse(r['isBase64Encoded']);self.assertEqual(json.loads(r['body'])['totalMinutes'],150)
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':'unit-test-token'})
    def test_http_base64(self):self.assertEqual(ratio.handler(self.http(encoded=True),Context())['statusCode'],200)
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':'unit-test-token'})
    def test_http_bad_token(self):self.assertEqual(ratio.handler(self.http(token='Bearer wrong'),Context())['statusCode'],401)
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':'unit-test-token'})
    def test_http_requires_platform_id(self):self.assertEqual(ratio.handler(self.http())['statusCode'],503)
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':''})
    def test_http_missing_configuration(self):self.assertEqual(ratio.handler(self.http(),Context())['statusCode'],503)
    def test_reject_bool_minutes(self):
        p=self.payload();p['subjects'][0]['minutes']=True
        with self.assertRaises(ValueError):ratio.handler(p)
    def test_reject_duplicate_subjects(self):
        p=self.payload();p['subjects'][1]['subjectId']=1
        with self.assertRaises(ValueError):ratio.handler(p)
    def test_reject_wrong_total(self):
        p=self.payload();p['totalMinutes']=151
        with self.assertRaises(ValueError):ratio.handler(p)
    def test_reject_reversed_dates(self):
        p=self.payload();p['from']='2026-12-08'
        with self.assertRaises(ValueError):ratio.handler(p)
    @patch.dict(os.environ,{'CLOUD_SERVICE_TOKEN':'unit-test-token'})
    def test_http_bad_json(self):
        e=self.http();e['body']='not json'
        self.assertEqual(ratio.handler(e,Context())['statusCode'],400)
    @patch.dict(os.environ,{'BACKEND_BASE_URL':'https://backend.invalid','CLOUD_INTERNAL_SECRET':'unit-test-secret'})
    def test_badge_sends_signed_same_job_for_manual_and_scheduled(self):
        class Response:
            def __enter__(self):return self
            def __exit__(self,*args):pass
            def read(self):return b'{"code":"OK","data":{"status":"SUCCEEDED"}}'
        requests=[]
        def send(req,timeout):requests.append(req);return Response()
        with patch.object(badge.urllib.request,'urlopen',side_effect=send):
            for mode in ['SCHEDULED','MANUAL']:
                result=badge.handler({'checkDate':'2026-12-11','mode':mode})
                self.assertEqual(result['status'],'SUCCEEDED')
        for req in requests:
            body=json.loads(req.data);self.assertEqual(body['jobKey'],'badge-check:2026-12-11')
            headers={k.lower():v for k,v in req.header_items()}
            expected=badge._sign('unit-test-secret','POST',badge.PATH,headers['x-cloud-timestamp'],headers['x-cloud-nonce'],req.data)
            self.assertEqual(headers['x-cloud-signature'],expected)
        self.assertNotEqual(requests[0].get_header('X-cloud-nonce'),requests[1].get_header('X-cloud-nonce'))
if __name__=='__main__':unittest.main()
