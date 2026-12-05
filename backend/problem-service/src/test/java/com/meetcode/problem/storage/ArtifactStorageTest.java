package com.meetcode.problem.storage;

import com.meetcode.problem.config.ProblemSettings;
import com.meetcode.problem.domain.ProblemModels.Visibility;
import com.meetcode.problem.integration.ObjectStorage;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactStorageTest {
    @Test void strictUtf8AndPartialUploadFailureAreControlled() throws Exception {
        assertThatThrownBy(() -> ArtifactStorage.utf8(new byte[]{(byte)0xc3,0x28})).isInstanceOf(RuntimeException.class);
        var storage=mock(ObjectStorage.class);
        var settings=new ProblemSettings(300,1000,131072,100,1048576,33554432,1000,false);
        var adapter=new ArtifactStorage(storage,settings,Clock.systemUTC());
        doNothing().doThrow(new java.io.IOException("synthetic outage")).when(storage).put(anyString(),any(),anyLong());
        var input=new MockMultipartFile("inputFile","ignored.txt","text/plain","1 2".getBytes(StandardCharsets.UTF_8));
        var output=new MockMultipartFile("expectedOutputFile","ignored.txt","text/plain","3".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> adapter.upload(java.util.UUID.randomUUID().toString(),Visibility.PUBLIC,input,output,null))
                .isInstanceOf(com.meetcode.problem.exception.ApiException.class);
        verify(storage,never()).delete(anyString());
    }
}
