const admin = db.getSiblingDB('admin');
if (!admin.auth(process.env.MONGO_ADMIN_USER, process.env.MONGO_ADMIN_PASSWORD)) throw new Error('Mongo bootstrap authentication failed');
const name=process.env.PROBLEM_MONGO_DB, user=process.env.PROBLEM_MONGO_USER;
if (!/^[a-z][a-z0-9_]*$/.test(name) || !/^[a-z][a-z0-9_]*$/.test(user)) throw new Error('Invalid Mongo identifier');
const target=db.getSiblingDB(name);
if (!target.getUser(user)) target.createUser({user,pwd:process.env.PROBLEM_MONGO_PASSWORD,roles:[{role:'readWrite',db:name}]});
else target.updateUser(user,{roles:[{role:'readWrite',db:name}]});
