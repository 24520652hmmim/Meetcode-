package com.meetcode.problem.integration;
import io.minio.*;
import java.io.*;
import org.springframework.stereotype.Component;
@Component public class ObjectStorage {
 private final MinioClient client;private final StorageProperties properties;
 public ObjectStorage(MinioClient client,StorageProperties properties){this.client=client;this.properties=properties;}
 private String key(String key){if(key==null||!key.startsWith("testcases/")||key.contains(".."))throw new IllegalArgumentException("Invalid storage prefix");return key;}
 public void put(String key,InputStream data,long size)throws Exception{if(size<0)throw new IllegalArgumentException("Known content length required");client.putObject(PutObjectArgs.builder().bucket(properties.bucket()).object(key(key)).stream(data,size,-1).contentType("application/octet-stream").build());}
 public InputStream get(String key)throws Exception{return client.getObject(GetObjectArgs.builder().bucket(properties.bucket()).object(key(key)).build());}
 public void delete(String key)throws Exception{client.removeObject(RemoveObjectArgs.builder().bucket(properties.bucket()).object(key(key)).build());}
 public boolean available()throws Exception{return client.bucketExists(BucketExistsArgs.builder().bucket(properties.bucket()).build());}
}
