package io.kestra.plugin.lambda.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.extern.jackson.Jacksonized;

import java.util.List;

/**
 * Data models matching the Lambda Cloud REST API v1 schemas.
 */
public final class LambdaModels {
    private LambdaModels() {
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Region {
        @Schema(title = "Region code", description = """
            The short region identifier (e.g., `us-west-1`).
            """)
        private final String name;

        @Schema(title = "Region description", description = """
            Human-readable region description.
            """)
        private final String description;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InstanceSpecs {
        @Schema(title = "vCPUs")
        private final Integer vcpus;

        @Schema(title = "Memory in GiB")
        @JsonProperty("memory_gib")
        private final Integer memoryGib;

        @Schema(title = "Storage in GiB")
        @JsonProperty("storage_gib")
        private final Integer storageGib;

        @Schema(title = "GPU count")
        private final Integer gpus;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InstanceType {
        @Schema(title = "Instance type name")
        private final String name;

        @Schema(title = "Instance type description")
        private final String description;

        @Schema(title = "GPU description")
        @JsonProperty("gpu_description")
        private final String gpuDescription;

        @Schema(title = "Price in US cents per hour")
        @JsonProperty("price_cents_per_hour")
        private final Integer priceCentsPerHour;

        @Schema(title = "Hardware specifications")
        private final InstanceSpecs specs;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InstanceTypeAvailability {
        @Schema(title = "Instance type metadata")
        @JsonProperty("instance_type")
        private final InstanceType instanceType;

        @Schema(title = "Regions with capacity available")
        @JsonProperty("regions_with_capacity_available")
        private final List<Region> regionsWithCapacityAvailable;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Instance {
        @Schema(title = "Instance ID")
        private final String id;

        @Schema(title = "Instance name")
        private final String name;

        @Schema(title = "Public IPv4 address")
        private final String ip;

        @Schema(title = "Private IPv4 address")
        @JsonProperty("private_ip")
        private final String privateIp;

        @Schema(title = "Current instance status (e.g., booting, active, terminating, terminated)")
        private final String status;

        @Schema(title = "SSH key names attached to the instance")
        @JsonProperty("ssh_key_names")
        private final List<String> sshKeyNames;

        @Schema(title = "Filesystem names attached to the instance")
        @JsonProperty("file_system_names")
        private final List<String> fileSystemNames;

        @Schema(title = "Instance region")
        private final Region region;

        @Schema(title = "Instance type")
        @JsonProperty("instance_type")
        private final InstanceType instanceType;

        @Schema(title = "Hostname")
        private final String hostname;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FilesystemUser {
        @Schema(title = "User ID")
        private final String id;

        @Schema(title = "Username")
        private final String username;

        @Schema(title = "Email")
        private final String email;
    }

    @Getter
    @Builder
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Filesystem {
        @Schema(title = "Filesystem ID")
        private final String id;

        @Schema(title = "Filesystem name")
        private final String name;

        @Schema(title = "Mount point path")
        @JsonProperty("mount_point")
        private final String mountPoint;

        @Schema(title = "Creation timestamp")
        private final String created;

        @Schema(title = "Region")
        private final Region region;

        @Schema(title = "Whether the filesystem is currently in use")
        @JsonProperty("is_in_use")
        private final Boolean isInUse;

        @Schema(title = "Bytes used")
        @JsonProperty("bytes_used")
        private final Long bytesUsed;

        @Schema(title = "Created by user")
        @JsonProperty("created_by")
        private final FilesystemUser createdBy;
    }

    @Getter
    @Builder
    @ToString
    @EqualsAndHashCode
    @Jacksonized
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SshKey {
        @Schema(title = "SSH key ID")
        private final String id;

        @Schema(title = "SSH key name")
        private final String name;

        @Schema(title = "OpenSSH public key")
        @JsonProperty("public_key")
        private final String publicKey;

        @ToString.Exclude
        @EqualsAndHashCode.Exclude
        @Schema(title = "Generated private key (only returned when Lambda generates a key pair)")
        @JsonProperty("private_key")
        private final String privateKey;
    }

    @Getter
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class LaunchRequest {
        @JsonProperty("region_name")
        private final String regionName;

        @JsonProperty("instance_type_name")
        private final String instanceTypeName;

        @JsonProperty("ssh_key_names")
        private final List<String> sshKeyNames;

        @JsonProperty("file_system_names")
        private final List<String> fileSystemNames;

        private final Integer quantity;
        private final String name;
    }

    @Getter
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class CreateFilesystemRequest {
        private final String name;
        private final String region;
    }

    @Getter
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class CreateSshKeyRequest {
        private final String name;

        @JsonProperty("public_key")
        private final String publicKey;
    }
}
