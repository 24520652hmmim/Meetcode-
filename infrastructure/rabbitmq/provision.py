import base64,json,os,time,urllib.request,urllib.parse,urllib.error
host='http://rabbitmq:15672/api/'
auth=base64.b64encode((os.environ['RABBITMQ_ADMIN_USER']+':'+os.environ['RABBITMQ_ADMIN_PASSWORD']).encode()).decode()
def call(method,path,data=None):
 request=urllib.request.Request(host+path,data=None if data is None else json.dumps(data).encode(),method=method,headers={'Authorization':'Basic '+auth,'Content-Type':'application/json'})
 with urllib.request.urlopen(request,timeout=5) as response:return response.read()
for attempt in range(30):
 try:call('GET','overview');break
 except (OSError,urllib.error.URLError):
  if attempt==29:raise SystemExit('Broker management API unavailable')
  time.sleep(2)
quote=lambda s:urllib.parse.quote(s,safe='')
vhost=quote(os.environ['RABBITMQ_VHOST']);user=quote(os.environ['RABBITMQ_APP_USER'])
try:
 call('PUT','vhosts/'+vhost,{})
 call('PUT','users/'+user,{'password':os.environ['RABBITMQ_APP_PASSWORD'],'tags':''})
 # Remove any stale grants on unrelated virtual hosts for this dedicated application user.
 grants=json.loads(call('GET','users/'+user+'/permissions'))
 for grant in grants:
  if grant['vhost']!=os.environ['RABBITMQ_VHOST']:call('DELETE','permissions/'+quote(grant['vhost'])+'/'+user)
 call('PUT','permissions/'+vhost+'/'+user,{'configure':'.*','write':'.*','read':'.*'})
except Exception:
 raise SystemExit('RabbitMQ provisioning failed; inspect broker configuration without printing secrets')
print('RabbitMQ scoped application access provisioned')

# Phase04 durable topology is declared by bootstrap admin, never a runtime user's broad configure grant.
try:
 for exchange in ('submission.events','evaluation.events','meetcode.dlx'):
  call('PUT','exchanges/'+vhost+'/'+quote(exchange),{'type':'topic','durable':True,'auto_delete':False,'internal':False,'arguments':{}})
 queues={
  'evaluation.requested.v1':{},
  'submission.evaluation.v1':{'x-dead-letter-exchange':'meetcode.dlx','x-dead-letter-routing-key':'submission.evaluation.failed.v1'},
  'recommendation.graded.v1':{},'battle.graded.v1':{},'submission.evaluation.dlq.v1':{}
 }
 for queue,arguments in queues.items():
  call('PUT','queues/'+vhost+'/'+quote(queue),{'durable':True,'auto_delete':False,'arguments':arguments})
 bindings=[('submission.events','evaluation.requested.v1','submission.requested.v1'),
  ('evaluation.events','submission.evaluation.v1','evaluation.started.v1'),('evaluation.events','submission.evaluation.v1','evaluation.completed.v1'),
  ('submission.events','recommendation.graded.v1','submission.graded.v1'),('submission.events','battle.graded.v1','submission.graded.v1'),
  ('meetcode.dlx','submission.evaluation.dlq.v1','submission.evaluation.failed.v1')]
 for exchange,queue,key in bindings:
  call('POST','bindings/'+vhost+'/e/'+quote(exchange)+'/q/'+quote(queue),{'routing_key':key,'arguments':{}})
 scopes={
  'SUBMISSION':('^submission[.]events$','^submission[.]evaluation[.]v1$'),
  'EVALUATION':('^evaluation[.]events$','^evaluation[.]requested[.]v1$'),
  'BATTLE':('^$','^battle[.]graded[.]v1$'),
  'RECOMMENDATION':('^$','^recommendation[.]graded[.]v1$')
 }
 for service,(write,read) in scopes.items():
  name=os.environ['RABBITMQ_'+service+'_USER'];password=os.environ['RABBITMQ_'+service+'_PASSWORD']
  call('PUT','users/'+quote(name),{'password':password,'tags':''})
  grants=json.loads(call('GET','users/'+quote(name)+'/permissions'))
  for grant in grants:
   if grant['vhost']!=os.environ['RABBITMQ_VHOST']:call('DELETE','permissions/'+quote(grant['vhost'])+'/'+quote(name))
  call('PUT','permissions/'+vhost+'/'+quote(name),{'configure':read,'write':write,'read':read})
except Exception:
 raise SystemExit('Phase04 broker topology/ACL provisioning failed; existing queues were not deleted')
print('Phase04 durable topology and scoped runtime broker users provisioned')
