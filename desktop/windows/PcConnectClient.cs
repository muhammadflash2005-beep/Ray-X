using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace RayX.Windows
{
    public sealed class PhoneFile
    {
        public string Name { get; private set; }
        public long Size { get; private set; }

        public PhoneFile(string name, long size)
        {
            Name = name ?? string.Empty;
            Size = size;
        }

        public override string ToString()
        {
            return Name + " (" + PcConnectClient.FormatSize(Size) + ")";
        }
    }

    public sealed class PcConnectClient
    {
        private const int DefaultPort = 8080;
        private const int RequestTimeoutMilliseconds = 30000;
        private readonly Uri _baseUri;
        private readonly string _pin;

        public PcConnectClient(string host, string pin, int port = DefaultPort)
        {
            if (string.IsNullOrWhiteSpace(host))
                throw new ArgumentException("Enter the Android phone's IP address.", "host");
            if (string.IsNullOrEmpty(pin) || pin.Length != 6 || !IsDigits(pin))
                throw new ArgumentException("The Ray-X PIN must contain exactly six digits.", "pin");
            if (port < 1 || port > 65535)
                throw new ArgumentOutOfRangeException("port");

            var cleanHost = host.Trim();
            if (cleanHost.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
                cleanHost = cleanHost.Substring("http://".Length);
            if (cleanHost.IndexOf('/') >= 0 || cleanHost.IndexOf('@') >= 0 || cleanHost.IndexOf(' ') >= 0)
                throw new ArgumentException("Enter only the phone's IP address or host name.", "host");
            if (Uri.CheckHostName(cleanHost) == UriHostNameType.Unknown)
                throw new ArgumentException("The phone address is not valid.", "host");

            _baseUri = new UriBuilder(Uri.UriSchemeHttp, cleanHost, port).Uri;
            _pin = pin;
        }

        public async Task UploadFileAsync(string filePath, IProgress<long> progress, CancellationToken cancellationToken)
        {
            if (string.IsNullOrWhiteSpace(filePath) || !File.Exists(filePath))
                throw new FileNotFoundException("Choose a file that exists.", filePath);

            var info = new FileInfo(filePath);
            var request = CreateRequest("/upload?pin=" + _pin + "&name=" + Uri.EscapeDataString(info.Name), "POST");
            request.ContentType = "application/octet-stream";
            request.ContentLength = info.Length;

            using (cancellationToken.Register(() => request.Abort()))
            {
                try
                {
                    using (var requestStream = await request.GetRequestStreamAsync().ConfigureAwait(false))
                    using (var source = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.Read, 65536, true))
                    {
                        await CopyWithProgressAsync(source, requestStream, info.Length, progress, cancellationToken).ConfigureAwait(false);
                    }

                    using (var response = (HttpWebResponse)await request.GetResponseAsync().ConfigureAwait(false))
                        EnsureSuccess(response);
                }
                catch (WebException ex)
                {
                    throw CreateRequestException(ex, cancellationToken);
                }
            }
        }

        public async Task<IReadOnlyList<PhoneFile>> ListFilesAsync(CancellationToken cancellationToken)
        {
            var request = CreateRequest("/api/files?pin=" + _pin, "GET");
            using (cancellationToken.Register(() => request.Abort()))
            {
                try
                {
                    using (var response = (HttpWebResponse)await request.GetResponseAsync().ConfigureAwait(false))
                    {
                        EnsureSuccess(response);
                        using (var stream = response.GetResponseStream())
                        {
                            var serializer = new DataContractJsonSerializer(typeof(List<PhoneFileDto>));
                            var rows = (List<PhoneFileDto>)serializer.ReadObject(stream);
                            var files = new List<PhoneFile>();
                            if (rows != null)
                            {
                                foreach (var row in rows)
                                {
                                    if (row != null && !string.IsNullOrWhiteSpace(row.Name) && row.Size >= 0)
                                        files.Add(new PhoneFile(row.Name, row.Size));
                                }
                            }
                            return files.AsReadOnly();
                        }
                    }
                }
                catch (WebException ex)
                {
                    throw CreateRequestException(ex, cancellationToken);
                }
            }
        }

        public async Task<string> DownloadFileAsync(PhoneFile file, string destinationDirectory, IProgress<long> progress, CancellationToken cancellationToken)
        {
            if (file == null) throw new ArgumentNullException("file");
            if (string.IsNullOrWhiteSpace(destinationDirectory)) throw new ArgumentException("Choose a download folder.", "destinationDirectory");
            if (!Directory.Exists(destinationDirectory)) Directory.CreateDirectory(destinationDirectory);

            var safeName = SafeFileName(file.Name);
            if (string.IsNullOrWhiteSpace(safeName)) throw new InvalidOperationException("The phone returned an invalid file name.");
            var finalPath = UniquePath(destinationDirectory, safeName);
            var partialPath = finalPath + "." + Guid.NewGuid().ToString("N") + ".part";
            var request = CreateRequest("/download?pin=" + _pin + "&name=" + Uri.EscapeDataString(file.Name), "GET");

            using (cancellationToken.Register(() => request.Abort()))
            {
                try
                {
                    using (var response = (HttpWebResponse)await request.GetResponseAsync().ConfigureAwait(false))
                    {
                        EnsureSuccess(response);
                        var expectedLength = response.ContentLength;
                        long received = 0;
                        using (var input = response.GetResponseStream())
                        using (var output = new FileStream(partialPath, FileMode.CreateNew, FileAccess.Write, FileShare.None, 65536, true))
                        {
                            var buffer = new byte[65536];
                            int count;
                            while ((count = await input.ReadAsync(buffer, 0, buffer.Length, cancellationToken).ConfigureAwait(false)) > 0)
                            {
                                await output.WriteAsync(buffer, 0, count, cancellationToken).ConfigureAwait(false);
                                received += count;
                                if (progress != null) progress.Report(received);
                            }
                            await output.FlushAsync(cancellationToken).ConfigureAwait(false);
                            output.Flush(true);
                        }

                        if (expectedLength >= 0 && received != expectedLength)
                            throw new EndOfStreamException("The download ended before the complete file arrived.");

                        File.Move(partialPath, finalPath);
                        return finalPath;
                    }
                }
                catch (WebException ex)
                {
                    throw CreateRequestException(ex, cancellationToken);
                }
                finally
                {
                    if (File.Exists(partialPath))
                    {
                        try { File.Delete(partialPath); } catch { }
                    }
                }
            }
        }

        private HttpWebRequest CreateRequest(string pathAndQuery, string method)
        {
            var uri = new Uri(_baseUri, pathAndQuery);
            var request = (HttpWebRequest)WebRequest.Create(uri);
            request.Method = method;
            request.Timeout = RequestTimeoutMilliseconds;
            request.ReadWriteTimeout = RequestTimeoutMilliseconds;
            request.KeepAlive = false;
            request.ServicePoint.Expect100Continue = false;
            return request;
        }

        private static async Task CopyWithProgressAsync(Stream input, Stream output, long total, IProgress<long> progress, CancellationToken token)
        {
            var buffer = new byte[65536];
            long copied = 0;
            int count;
            while ((count = await input.ReadAsync(buffer, 0, buffer.Length, token).ConfigureAwait(false)) > 0)
            {
                await output.WriteAsync(buffer, 0, count, token).ConfigureAwait(false);
                copied += count;
                if (progress != null) progress.Report(copied);
            }
            if (copied != total) throw new EndOfStreamException("The selected file changed while it was being sent.");
            await output.FlushAsync(token).ConfigureAwait(false);
        }

        private static void EnsureSuccess(HttpWebResponse response)
        {
            var code = (int)response.StatusCode;
            if (code < 200 || code >= 300)
                throw new InvalidOperationException("Android PC Connect returned HTTP " + code + " (" + response.StatusDescription + ").");
        }

        private static Exception CreateRequestException(WebException exception, CancellationToken token)
        {
            if (token.IsCancellationRequested)
                return new OperationCanceledException("The transfer was cancelled.", exception, token);

            var response = exception.Response as HttpWebResponse;
            if (response != null)
            {
                var message = "Android PC Connect returned HTTP " + (int)response.StatusCode + " (" + response.StatusDescription + ").";
                try
                {
                    using (response)
                    using (var reader = new StreamReader(response.GetResponseStream() ?? Stream.Null))
                    {
                        var detail = reader.ReadToEnd();
                        if (!string.IsNullOrWhiteSpace(detail)) message += " " + detail;
                    }
                }
                catch { }
                return new InvalidOperationException(message, exception);
            }
            return new InvalidOperationException("Could not reach Android PC Connect. Check that the phone and PC are on the same Wi-Fi network and that PC Connect is running.", exception);
        }

        private static string SafeFileName(string name)
        {
            var candidate = (name ?? string.Empty).Replace('\\', '/');
            candidate = candidate.Substring(candidate.LastIndexOf('/') + 1);
            foreach (var invalid in Path.GetInvalidFileNameChars())
                candidate = candidate.Replace(invalid, '_');
            candidate = candidate.Trim().TrimEnd('.');
            if (candidate == "." || candidate == "..") return string.Empty;

            var deviceStem = Path.GetFileNameWithoutExtension(candidate).TrimEnd(' ', '.').ToUpperInvariant();
            var reserved = deviceStem == "CON" || deviceStem == "PRN" || deviceStem == "AUX" || deviceStem == "NUL";
            if (!reserved && deviceStem.Length == 4)
            {
                var prefix = deviceStem.Substring(0, 3);
                var digit = deviceStem[3];
                reserved = (prefix == "COM" || prefix == "LPT") && digit >= '1' && digit <= '9';
            }
            return reserved ? "_" + candidate : candidate;
        }

        private static string UniquePath(string directory, string name)
        {
            var path = Path.Combine(directory, name);
            if (!File.Exists(path)) return path;
            var extension = Path.GetExtension(name);
            var stem = Path.GetFileNameWithoutExtension(name);
            var index = 1;
            do
            {
                path = Path.Combine(directory, stem + " (" + index++ + ")" + extension);
            } while (File.Exists(path));
            return path;
        }

        private static bool IsDigits(string value)
        {
            foreach (var character in value)
                if (character < '0' || character > '9') return false;
            return true;
        }

        public static string FormatSize(long bytes)
        {
            if (bytes < 1024) return bytes + " B";
            if (bytes < 1024L * 1024) return (bytes / 1024.0).ToString("0.0") + " KB";
            if (bytes < 1024L * 1024 * 1024) return (bytes / (1024.0 * 1024)).ToString("0.0") + " MB";
            return (bytes / (1024.0 * 1024 * 1024)).ToString("0.00") + " GB";
        }

        [DataContract]
        private sealed class PhoneFileDto
        {
            [DataMember(Name = "name")] public string Name { get; set; }
            [DataMember(Name = "size")] public long Size { get; set; }
        }
    }
}
