#!/usr/bin/env python3
"""Opt-in real Gateway/User flow. Creates one synthetic local account; never prints tokens."""
import http.cookiejar,json,os,secrets,sys,urllib.request,urllib.error,uuid
if os.environ.get('SPRING_PROFILES_ACTIVE')!='local':sys.exit('Local profile required for this explicit smoke script')
if os.environ.get('AUTH_USER_ROUTES_ENABLED','false').lower()!='true':sys.exit('Enable AUTH_USER_ROUTES_ENABLED after reviewing security acceptance requirements')
gateway='http://127.0.0.1:'+os.environ.get('GATEWAY_PORT','8080')
user='http://127.0.0.1:'+os.environ.get('USER_PORT','8081')
origin=os.environ['AUTH_ALLOWED_ORIGINS'].split(',')[0]
jar=http.cookiejar.CookieJar()
client=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
def call(base,path,method='GET',body=None,access=None,expected=200,send_origin=True):
 headers={'X-Request-ID':str(uuid.uuid4())}
 if send_origin:headers['Origin']=origin
 if access:headers['Authorization']='Bearer '+access
 if body is not None:headers['Content-Type']='application/json'
 req=urllib.request.Request(base+path,method=method,headers=headers,data=None if body is None else json.dumps(body).encode())
 try:
  with client.open(req,timeout=8) as response:status=response.status;data=response.read();response_headers=response.headers
 except urllib.error.HTTPError as failure:status=failure.code;data=failure.read();response_headers=failure.headers
 allowed=expected if isinstance(expected,tuple) else (expected,)
 if status not in allowed:raise SystemExit('FAIL '+method+' '+path+' status='+str(status))
 result=json.loads(data) if data else None
 if result and result.get('requestId')!=response_headers.get('X-Request-ID'):raise SystemExit('FAIL request ID consistency')
 return result,response_headers
name='smoke_'+secrets.token_hex(6)
password=secrets.token_urlsafe(24)
register,_=call(gateway,'/api/v1/auth/register','POST',{'username':name,'email':name+'@example.test','password':password,'displayName':'Synthetic smoke account'},expected=201)
if register['data']['rating']!=1200:sys.exit('FAIL initial rating')
login,headers=call(gateway,'/api/v1/auth/login','POST',{'identifier':name,'password':password})
if headers.get('Cache-Control')!='no-store':sys.exit('FAIL auth cache policy')
access=login['data']['accessToken']
call(user,'/api/v1/users/me',expected=401)
profile,_=call(gateway,'/api/v1/users/me',access=access)
call(user,'/api/v1/users/me',access=access)
if profile['data']['username']!=name:sys.exit('FAIL owner profile')
uid=profile['data']['id']
public,_=call(gateway,'/api/v1/users/'+uid,access=access)
if 'email' in public['data'] or 'roles' in public['data']:sys.exit('FAIL public profile privacy')
call(gateway,'/api/v1/users/me','PATCH',{'displayName':'Updated synthetic name'},access=access)
call(gateway,'/api/v1/users/'+uid+'/rating-history',access=access)
call(gateway,'/api/v1/auth/refresh','POST',expected=403,send_origin=False)
refresh,_=call(gateway,'/api/v1/auth/refresh','POST',access='expired-or-invalid')
access=refresh['data']['accessToken']
call(gateway,'/api/v1/auth/logout','POST',access='expired-or-invalid',expected=204)
call(gateway,'/api/v1/auth/refresh','POST',expected=401)
call(gateway,'/api/v1/auth/logout','POST',expected=204)
for path in ('/api/v1/users/me/submissions','/api/v1/users/me/battles','/api/v1/users/me/skills','/api/v1/users/me/recommendations','/internal/users'):
 call(gateway,path,access=access,expected=(401,403,404))
jar.clear()
print('PASS Gateway/User auth flow, direct-service validation, cookie logout and route ownership checks')
print('One synthetic account remains in the project-owned local DB; no production data or volumes removed')
