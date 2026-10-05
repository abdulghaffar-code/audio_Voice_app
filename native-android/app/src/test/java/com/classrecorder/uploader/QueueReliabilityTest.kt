package com.classrecorder.uploader

import com.classrecorder.uploader.data.fingerprint
import com.classrecorder.uploader.drive.UploadProtocol
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class QueueReliabilityTest {
    @Test fun rescansHaveTheSameIdentity() { assertEquals(fingerprint("content://recordings/1", 42, 100), fingerprint("content://recordings/1", 42, 100)) }
    @Test fun changingSizeOrModificationProducesNewIdentity() {
        val original = fingerprint("content://recordings/1", 42, 100)
        assertNotEquals(original, fingerprint("content://recordings/1", 43, 100))
        assertNotEquals(original, fingerprint("content://recordings/1", 42, 101))
        assertNotEquals(original, fingerprint("content://recordings/2", 42, 100))
    }
    @Test fun missingRangeMeansNoBytesAcknowledged() { assertEquals(0L, UploadProtocol.nextOffset(null, 4096)) }
    @Test fun resumeStartsAfterLastAcknowledgedByte() { assertEquals(262144L, UploadProtocol.nextOffset("bytes=0-262143", 1048576)) }
    @Test(expected = IOException::class) fun rejectOutOfBoundsAcknowledgement() { UploadProtocol.nextOffset("bytes=0-999", 100) }
    @Test(expected = IOException::class) fun rejectMalformedAcknowledgement() { UploadProtocol.nextOffset("bytes=10-20", 100) }
}
