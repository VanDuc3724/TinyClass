package com.tinyclass.storage;

import com.tinyclass.auth.*;
import com.tinyclass.common.api.*;
import com.tinyclass.common.audit.*;
import com.tinyclass.common.persistence.Timestamps;
import com.tinyclass.storage.FileDtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.time.Duration;
import java.util.*;

@Service
public class FileService {
    private static final Logger log=LoggerFactory.getLogger(FileService.class);
    private static final Duration UPLOAD_IDLE_LIMIT=Duration.ofHours(1);
    private final StoredFileRepository files;
    private final StorageConnectionRepository connections;
    private final UserAccountRepository users;
    private final AuditEventRepository audit;
    private final DatabaseStorageAdapter local;
    private final StorageAdapters adapters;
    private final DriveSettings drive;
    private final TransactionTemplate tx;
    private final long quota;
    private final UploadMedia media;
    public FileService(StoredFileRepository files, StorageConnectionRepository connections, UserAccountRepository users,
            AuditEventRepository audit, DatabaseStorageAdapter local, PlatformTransactionManager transactions,
            @Value("${tinyclass.storage.quota-bytes}") long quota, UploadMedia media, StorageAdapters adapters, DriveSettings drive) {
        this.files=files; this.connections=connections; this.users=users; this.audit=audit; this.local=local;
        this.adapters=adapters; this.drive=drive;
        this.tx=new TransactionTemplate(transactions); this.quota=quota; this.media=media;
        if(quota<=0) throw new IllegalStateException("Storage quota must be positive");
    }
    public List<ConnectionView> connections(UUID actor) {
        return tx.execute(status->{
            ensureLocal(actor);
            var available=connections.findByTeacherId(actor);
            available.forEach(this::discardStaleUploads);
            long used=files.used(actor);
            return available.stream().sorted(Comparator.comparing(StorageConnection::isDefaultStorage).reversed())
                .map(c->new ConnectionView(c.getId(),c.getProvider(),c.getDisplayName(),c.getAccountEmail(),status(c),c.isDefaultStorage(),used,quota)).toList(); });
    }
    private StorageConnection ensureLocal(UUID actor) {
        users.lockById(actor).orElseThrow(FileService::missing);
        return connections.findByTeacherIdAndProvider(actor,"LOCAL").orElseGet(()->connections.saveAndFlush(
                new StorageConnection(actor,connections.findByTeacherIdAndDefaultStorageTrue(actor).isEmpty())));
    }
    private void discardStaleUploads(StorageConnection connection) {
        // Recover reservations left behind when the process stops during an upload.
        for(var file:files.lockStaleUploads(connection.getId(),Timestamps.now().minus(UPLOAD_IDLE_LIMIT))) failUpload(file,connection.getProvider());
    }
    private void failUpload(StoredFile file,String provider) {
        if("LOCAL".equals(provider)) local.deleteChunks(file.getId());
        file.failed();
    }

    private String status(StorageConnection connection) {
        return "GOOGLE_DRIVE".equals(connection.getProvider()) && !drive.enabled ? "DISCONNECTED" : connection.getStatus();
    }

    private StorageAdapter availableStorage(StorageConnection connection) {
        if(!"CONNECTED".equals(status(connection))) {
            if("GOOGLE_DRIVE".equals(connection.getProvider()) && drive.enabled) throw problem(HttpStatus.SERVICE_UNAVAILABLE,
                    "DRIVE_RECONNECT_REQUIRED","Kho Google Drive của cô đang mất kết nối. Giữ nội dung nháp và thử lại sau khi cô kết nối lại.");
            throw unavailable();
        }
        return adapters.require(connection.getProvider());
    }
    public PageResponse<FileView> list(UUID actor,String q,String purpose,String mediaType,String status,int page,int size) {
        if(page<0||size<1||size>100) throw problem(HttpStatus.BAD_REQUEST,"INVALID_PAGINATION","Phân trang chưa hợp lệ.");
        if(q!=null&&q.length()>150) throw problem(HttpStatus.BAD_REQUEST,"INVALID_SEARCH","Từ khóa tối đa 150 ký tự.");
        if(purpose!=null&&!Set.of("LESSON_ASSET","PROFILE_ASSET","NOTE_ASSET","REVIEW_ASSET").contains(purpose))
            throw problem(HttpStatus.BAD_REQUEST,"INVALID_PURPOSE","Mục đích tệp chưa hợp lệ.");
        if(mediaType!=null&&!Set.of("image","audio").contains(mediaType))
            throw problem(HttpStatus.BAD_REQUEST,"INVALID_MEDIA_TYPE","Chọn ảnh hoặc âm thanh.");
        if(status!=null&&!Set.of("UPLOADING","READY","FAILED").contains(status))
            throw problem(HttpStatus.BAD_REQUEST,"INVALID_STATUS","Trạng thái tệp chưa hợp lệ.");
        Specification<StoredFile> filter=(root,query,cb)->{
            var where=cb.and(cb.equal(root.get("uploadedBy"),actor),cb.notEqual(root.get("status"),"DELETED"));
            if(q!=null&&!q.isBlank()) where=cb.and(where,cb.like(cb.lower(root.get("originalName")),"%"+q.strip().toLowerCase(Locale.ROOT)
                    .replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%",'\\'));
            if(purpose!=null) where=cb.and(where,cb.equal(root.get("purpose"),purpose));
            if(mediaType!=null) where=cb.and(where,cb.like(root.get("mimeType"),mediaType+"/%"));
            if(status!=null) where=cb.and(where,cb.equal(root.get("status"),status));
            return where;
        };
        return PageResponse.from(files.findAll(filter,PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.desc("id")))).map(this::view));
    }
    public FileView detail(UUID actor,UUID id) { return view(owned(actor,id)); }
    public FileView upload(UUID actor,MultipartFile part,UUID connectionId,String purpose,boolean allowed,String trace) {
        if(!Set.of("LESSON_ASSET","PROFILE_ASSET","NOTE_ASSET","REVIEW_ASSET").contains(purpose))
            throw problem(HttpStatus.BAD_REQUEST,"INVALID_PURPOSE","Chưa hỗ trợ mục đích upload này.");
        return uploadTo(actor,actor,part,connectionId,purpose,allowed,null,null,Set.of(),trace);
    }
    public FileView uploadSubmission(UUID parent,UUID teacher,UUID child,UUID item,MultipartFile part,Set<String> responses,String trace) {
        return uploadTo(parent,teacher,part,null,"SUBMISSION_ASSET",false,child,item,responses,trace);
    }
    private FileView uploadTo(UUID actor,UUID teacher,MultipartFile part,UUID connectionId,String purpose,boolean allowed,
            UUID child,UUID item,Set<String> responses,String trace) {
        try(var prepared=media.prepare(part,purpose,responses)) {
            return store(actor,teacher,prepared,connectionId,purpose,allowed,child,item,trace);
        }
    }
    private FileView store(UUID actor,UUID teacher,UploadMedia.Prepared prepared,UUID connectionId,String purpose,boolean allowed,
            UUID child,UUID item,String trace) {
        long expectedSize=prepared.size();
        UploadReservation reservation=tx.execute(status->{
            var localConnection=ensureLocal(teacher); // Teacher lock also serializes family quota reservations.
            var connection=connectionId==null?connections.findByTeacherIdAndDefaultStorageTrue(teacher).orElse(localConnection)
                    :connections.findByIdAndTeacherId(connectionId,teacher).orElseThrow(FileService::missing);
            var storage=availableStorage(connection);
            connections.findByTeacherId(teacher).forEach(this::discardStaleUploads);
            if(files.used(teacher)+expectedSize>quota) return null;
            var reservedFile=new StoredFile(actor,connection.getId(),purpose,allowed,
                    teacher+"/"+UUID.randomUUID()+"."+prepared.extension(),prepared.name(),prepared.mime(),expectedSize);
            if(child!=null) reservedFile.submissionContext(child,item);
            return new UploadReservation(files.saveAndFlush(reservedFile),storage);
        });
        if(reservation==null) throw problem(HttpStatus.CONFLICT,"STORAGE_QUOTA_EXCEEDED","Kho đã hết dung lượng cho phép.");
        var reserved=reservation.file();
        try {
            StorageAdapter.Written written;
            // UPLOADING keeps committed chunks private until the full stream has been verified.
            try(var input=prepared.open()) {
                written=reservation.storage().writeUpload(reserved,input,prepared.limit());
            }
            if(written.size()!=expectedSize) throw new IllegalStateException("Upload size changed");
            return tx.execute(status->{
                var saved=files.lockOwned(reserved.getId(),actor).orElseThrow(FileService::missing);
                if(!"UPLOADING".equals(saved.getStatus())) throw unavailable();
                saved.ready(written); files.flush();
                audit.save(new AuditEvent(actor,"FILE_UPLOADED","FILE",saved.getId(),Map.of("purpose",purpose,"sizeBytes",written.size()),null,trace));
                return view(saved);
            });
        } catch(IOException | RuntimeException failure) {
            try {
                tx.executeWithoutResult(status->files.lockOwned(reserved.getId(),actor)
                        .filter(file->"UPLOADING".equals(file.getStatus())).ifPresent(file->failUpload(file,reservation.storage().provider())));
            } catch(RuntimeException cleanup) {
                log.warn("Could not clean up failed upload {}",reserved.getId(),cleanup);
            }
            if(failure instanceof ApiException api) throw api;
            throw unavailable();
        }
    }
    private record UploadReservation(StoredFile file, StorageAdapter storage) {}
    public FileView policy(UUID actor,UUID id,PolicyInput input,String trace) {
        return tx.execute(status->{
            var file=files.lockOwned(id,actor).orElseThrow(FileService::missing);
            if(!"READY".equals(file.getStatus())) throw missing();
            if(!Objects.equals(file.getVersion(),input.version())) throw problem(HttpStatus.CONFLICT,"VERSION_CONFLICT","Tệp đã thay đổi; tải lại trước khi lưu.");
            if(!"LESSON_ASSET".equals(file.getPurpose())) throw problem(HttpStatus.CONFLICT,"INVALID_PURPOSE","Chỉ học liệu dùng cờ cho phép tải.");
            file.policy(input.learnerDownloadAllowed()); files.flush();
            audit.save(new AuditEvent(actor,"FILE_POLICY_CHANGED","FILE",id,Map.of("learnerDownloadAllowed",input.learnerDownloadAllowed()),null,trace));
            return view(file);
        });
    }
    public record Content(Resource resource,String mime,String name,long size,String checksum) {}
    public Content content(UUID actor,UUID id) { return content(owned(actor,id)); }
    public Content content(StoredFile file) {
        if(!"READY".equals(file.getStatus())) throw missing();
        var connection=connections.findById(file.getStorageConnectionId()).orElseThrow(FileService::missing);
        try { return new Content(availableStorage(connection).read(file),file.getMimeType(),file.getOriginalName(),file.getSizeBytes(),file.getChecksum()); }
        catch(IOException failure) { throw unavailable(); }
    }
    public StoredFile owned(UUID actor,UUID id) { return files.findByIdAndUploadedBy(id,actor).filter(f->!"DELETED".equals(f.getStatus())).orElseThrow(FileService::missing); }
    public StoredFile ownedForAssociation(UUID actor, UUID id) {
        return files.shareOwned(id, actor).orElseThrow(FileService::missing);
    }
    public StoredFile submissionAsset(UUID id,UUID child,UUID item) {
        return files.findById(id).filter(f->"SUBMISSION_ASSET".equals(f.getPurpose())&&"READY".equals(f.getStatus())
                &&child.equals(f.getContextStudentId())&&item.equals(f.getContextAssignmentItemId())).orElseThrow(FileService::missing);
    }
    public static String responseType(String mime) {
        return mime.startsWith("image/")?"IMAGE":mime.startsWith("audio/")?"AUDIO":mime.startsWith("video/")?"VIDEO":"UNSUPPORTED";
    }
    private FileView view(StoredFile file) { return FileView.from(file,connections.findById(file.getStorageConnectionId()).orElseThrow(FileService::missing).getProvider()); }
    private static ApiException problem(HttpStatus status,String code,String message) { return new ApiException(status,code,message); }
    private static ApiException unavailable() { return problem(HttpStatus.SERVICE_UNAVAILABLE,"STORAGE_UNAVAILABLE","Tệp/kho tạm không khả dụng. Giữ nội dung nháp và thử lại sau."); }
    private static ApiException missing() { return problem(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","Không tìm thấy tệp."); }
}
