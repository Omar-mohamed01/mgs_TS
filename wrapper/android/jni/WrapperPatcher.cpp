#include <jni.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "DiscIO/Blob.h"

#ifndef XD3_POSIX
#define XD3_POSIX 1
#endif
#ifndef XD3_USE_LARGEFILE64
#define XD3_USE_LARGEFILE64 1
#endif
#ifndef EXTERNAL_COMPRESSION
#define EXTERNAL_COMPRESSION 0
#endif
#ifndef SECONDARY_DJW
#define SECONDARY_DJW 1
#endif
#ifndef SECONDARY_FGK
#define SECONDARY_FGK 1
#endif
#ifndef SECONDARY_LZMA
#define SECONDARY_LZMA 1
#endif
#ifndef XD3_MAIN
#define XD3_MAIN 0
#endif
#ifndef SIZEOF_SIZE_T
#define SIZEOF_SIZE_T __SIZEOF_SIZE_T__
#endif
#ifndef SIZEOF_UNSIGNED_INT
#define SIZEOF_UNSIGNED_INT 4
#endif
#ifndef SIZEOF_UNSIGNED_LONG
#define SIZEOF_UNSIGNED_LONG __SIZEOF_LONG__
#endif
#ifndef SIZEOF_UNSIGNED_LONG_LONG
#define SIZEOF_UNSIGNED_LONG_LONG 8
#endif

extern "C" {
#include "xdelta3/xdelta3.h"
}

namespace {
std::atomic<int> g_progress{0};
std::atomic<bool> g_cancel{false};
std::mutex g_error_mutex;
std::string g_last_error;

void SetLastError(const std::string& msg) {
  std::lock_guard<std::mutex> lock(g_error_mutex);
  g_last_error = msg;
}

std::string JStringToStd(JNIEnv* env, jstring jstr) {
  if (!jstr) return "";
  const char* chars = env->GetStringUTFChars(jstr, nullptr);
  std::string out(chars ? chars : "");
  if (chars) env->ReleaseStringUTFChars(jstr, chars);
  return out;
}
}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_org_dolphinemu_dolphinemu_NativeLibrary_cancelDiscPatch(JNIEnv*, jclass) {
  g_cancel.store(true);
}

JNIEXPORT jint JNICALL
Java_org_dolphinemu_dolphinemu_NativeLibrary_getDiscPatchProgress(JNIEnv*, jclass) {
  return static_cast<jint>(g_progress.load());
}

JNIEXPORT jstring JNICALL
Java_org_dolphinemu_dolphinemu_NativeLibrary_getDiscPatchError(JNIEnv* env, jclass) {
  std::lock_guard<std::mutex> lock(g_error_mutex);
  return env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT jboolean JNICALL
Java_org_dolphinemu_dolphinemu_NativeLibrary_convertRvzToIso(
    JNIEnv* env, jclass, jstring jSrcPath, jstring jOutPath) {
  g_cancel.store(false);
  g_progress.store(0);
  SetLastError("");

  const std::string src_path = JStringToStd(env, jSrcPath);
  const std::string out_path = JStringToStd(env, jOutPath);

  std::unique_ptr<DiscIO::BlobReader> reader = DiscIO::CreateBlobReader(src_path);
  if (!reader) {
    SetLastError("Failed to open disc image: " + src_path);
    return JNI_FALSE;
  }

  const u64 total_size = reader->GetDataSize();
  if (total_size == 0) {
    SetLastError("Disc image reports 0 bytes.");
    return JNI_FALSE;
  }

  FILE* out_fp = std::fopen(out_path.c_str(), "wb");
  if (!out_fp) {
    SetLastError("Failed to create output ISO: " + out_path);
    return JNI_FALSE;
  }

  constexpr size_t kChunkSize = 1024 * 1024;
  std::vector<u8> buf(kChunkSize);
  u64 offset = 0;

  while (offset < total_size) {
    if (g_cancel.load()) {
      std::fclose(out_fp);
      SetLastError("Cancelled by user.");
      return JNI_FALSE;
    }

    const size_t to_read =
        static_cast<size_t>(std::min<u64>(kChunkSize, total_size - offset));
    if (!reader->Read(offset, to_read, buf.data())) {
      std::fclose(out_fp);
      SetLastError("Read error while decompressing disc at offset " + std::to_string(offset));
      return JNI_FALSE;
    }

    if (std::fwrite(buf.data(), 1, to_read, out_fp) != to_read) {
      std::fclose(out_fp);
      SetLastError("Write error (check free storage space).");
      return JNI_FALSE;
    }

    offset += to_read;
    g_progress.store(static_cast<int>((offset * 100ULL) / total_size));
  }

  std::fflush(out_fp);
  std::fclose(out_fp);
  g_progress.store(100);
  return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_org_dolphinemu_dolphinemu_NativeLibrary_applyXdeltaPatch(
    JNIEnv* env, jclass, jstring jSrcIsoPath, jstring jPatchPath, jstring jOutIsoPath) {
  g_cancel.store(false);
  g_progress.store(0);
  SetLastError("");

  const std::string src_path = JStringToStd(env, jSrcIsoPath);
  const std::string patch_path = JStringToStd(env, jPatchPath);
  const std::string out_path = JStringToStd(env, jOutIsoPath);

  FILE* src_fp = std::fopen(src_path.c_str(), "rb");
  if (!src_fp) {
    SetLastError("Cannot open source ISO: " + src_path);
    return JNI_FALSE;
  }

  FILE* patch_fp = std::fopen(patch_path.c_str(), "rb");
  if (!patch_fp) {
    std::fclose(src_fp);
    SetLastError("Cannot open xdelta patch: " + patch_path);
    return JNI_FALSE;
  }

  FILE* out_fp = std::fopen(out_path.c_str(), "wb");
  if (!out_fp) {
    std::fclose(src_fp);
    std::fclose(patch_fp);
    SetLastError("Cannot create patched ISO: " + out_path);
    return JNI_FALSE;
  }

  fseeko(src_fp, 0, SEEK_END);
  const xoff_t src_size = static_cast<xoff_t>(ftello(src_fp));
  fseeko(src_fp, 0, SEEK_SET);

  xd3_config config;
  xd3_stream stream;
  xd3_source source;
  std::memset(&stream, 0, sizeof(stream));
  std::memset(&source, 0, sizeof(source));

  xd3_init_config(&config, XD3_ADLER32);
  config.winsize = 1 << 20;

  if (xd3_config_stream(&stream, &config) != 0) {
    std::fclose(src_fp);
    std::fclose(patch_fp);
    std::fclose(out_fp);
    SetLastError("xd3_config_stream failed.");
    return JNI_FALSE;
  }

  constexpr usize_t kBlkSize = 1 << 20;
  std::vector<uint8_t> src_blk(kBlkSize);
  std::vector<uint8_t> in_buf(256 * 1024);

  source.blksize = kBlkSize;
  source.curblkno = static_cast<xoff_t>(-1);
  source.curblk = src_blk.data();
  source.max_winsize = kBlkSize;

  if (xd3_set_source_and_size(&stream, &source, src_size) != 0) {
    xd3_free_stream(&stream);
    std::fclose(src_fp);
    std::fclose(patch_fp);
    std::fclose(out_fp);
    SetLastError("xd3_set_source_and_size failed.");
    return JNI_FALSE;
  }

  xoff_t total_written = 0;
  bool ok = true;
  bool eof_reached = false;

  while (!eof_reached && ok) {
    if (g_cancel.load()) {
      SetLastError("Cancelled by user.");
      ok = false;
      break;
    }

    const size_t read_bytes = std::fread(in_buf.data(), 1, in_buf.size(), patch_fp);
    if (read_bytes < in_buf.size()) {
      if (std::ferror(patch_fp)) {
        SetLastError("Failed reading xdelta patch file.");
        ok = false;
        break;
      }
      eof_reached = true;
      xd3_set_flags(&stream, XD3_FLUSH | stream.flags);
    }

    xd3_avail_input(&stream, in_buf.data(), static_cast<usize_t>(read_bytes));

    bool need_more_input = false;
    while (!need_more_input && ok) {
      if (g_cancel.load()) {
        SetLastError("Cancelled by user.");
        ok = false;
        break;
      }

      const int ret = xd3_decode_input(&stream);
      switch (ret) {
        case XD3_INPUT:
          need_more_input = true;
          break;

        case XD3_OUTPUT: {
          if (stream.avail_out > 0) {
            if (std::fwrite(stream.next_out, 1, stream.avail_out, out_fp) != stream.avail_out) {
              SetLastError("Write error on patched ISO (check free storage).");
              ok = false;
              break;
            }
            total_written += stream.avail_out;
            if (src_size > 0) {
              const int pct = static_cast<int>(std::min<xoff_t>(99ULL, (total_written * 100ULL) / src_size));
              g_progress.store(pct);
            }
          }
          xd3_consume_output(&stream);
          break;
        }

        case XD3_GETSRCBLK: {
          const xoff_t blk_offset = source.getblkno * source.blksize;
          if (fseeko(src_fp, static_cast<off_t>(blk_offset), SEEK_SET) != 0) {
            SetLastError("Seek error in source ISO.");
            ok = false;
            break;
          }
          const size_t n = std::fread(src_blk.data(), 1, source.blksize, src_fp);
          source.onblk = static_cast<usize_t>(n);
          source.curblkno = source.getblkno;
          source.curblk = src_blk.data();
          break;
        }

        case XD3_GOTHEADER:
        case XD3_WINSTART:
        case XD3_WINFINISH:
          break;

        default: {
          const char* msg = stream.msg ? stream.msg : "xdelta3 decode error (source ISO mismatch?)";
          SetLastError(std::string(msg));
          ok = false;
          break;
        }
      }
    }
  }

  xd3_close_stream(&stream);
  xd3_free_stream(&stream);
  std::fclose(src_fp);
  std::fclose(patch_fp);
  std::fflush(out_fp);
  std::fclose(out_fp);

  if (ok) g_progress.store(100);
  return ok ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"