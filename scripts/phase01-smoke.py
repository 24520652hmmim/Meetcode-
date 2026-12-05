"""Explicitly invoked smoke checks. Does not mutate infrastructure or app data."""
import json,os,time,urllib.request,urllib.error,uuid
services={'gateway':8080,'user':8081,'problem':8082,'submission':8083,'evaluation':8084,'battle':8085,'recommendation':8086}
def port(key):return os.environ.get(key.upper()+'_PORT',str(services[key]))
def check(url,status=200,json_body=False):
 request=urllib.request.Request(url,headers={'X-Request-ID':str(uuid.uuid4())})
 try:
  with urllib.request.urlopen(request,timeout=6) as response:code=response.status;body=response.read();headers=response.headers
 except urllib.error.HTTPError as error:code=error.code;body=error.read();headers=error.headers
 if code not in (status if isinstance(status,tuple) else (status,)):raise RuntimeError('Unexpected HTTP status '+str(code)+' for '+url)
 return (json.loads(body) if json_body else body),headers
for service in services:
 for group in ('liveness','readiness'):
  url='http://127.0.0.1:'+port(service)+'/actuator/health/'+group
  deadline=time.monotonic()+45
  while True:
   try:
    body,_=check(url,json_body=True)
    if body['status']!='UP':raise RuntimeError('Health not UP')
    break
   except (OSError,RuntimeError):
    if time.monotonic()>deadline:raise SystemExit('FAIL '+service+' '+group)
    time.sleep(1)
  print('PASS',service,group)
for service in ('user','problem','submission','battle','recommendation'):
 url='http://127.0.0.1:'+port('gateway')+'/api/v1/system/'+service+'/ping'
 body,headers=check(url,json_body=True)
 if body.get('data',{}).get('service')!=service+'-service' or str(uuid.UUID(body['requestId']))!=headers['X-Request-ID']:raise SystemExit('FAIL envelope '+service)
 for path in ('/v3/api-docs','/swagger-ui/index.html'):
  body,_=check('http://127.0.0.1:'+port(service)+path,json_body=path=='/v3/api-docs')
  if isinstance(body,dict) and ('openapi' not in body or '/api/v1/system/'+service+'/ping' not in body.get('paths',{})):raise SystemExit('FAIL OpenAPI '+service)
 print('PASS',service,'gateway ping and docs')
for path in ('/internal/secret','/api/v1/users/me','/api/v1/problems','/api/v1/system/evaluation/ping','/v3/api-docs','/actuator/env','/actuator/health/downstream'):
 check('http://127.0.0.1:'+port('gateway')+path,status=(401,403,404))
print('PASS gateway denied paths')
