using Microsoft.VisualStudio.TestTools.UnitTesting;
using RayX.Windows;
using System;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace RayX.Windows.Tests
{
    [TestClass]
    public class PcConnectClientTests
    {
        [TestMethod]
        public void ConstructorRejectsPinThatIsNotSixDigits()
        {
            Assert.ThrowsException<ArgumentException>(() => new PcConnectClient("127.0.0.1", "12345", 8080));
        }

        [TestMethod]
        public async Task UploadEncodesFileNameAndSendsRawBytes()
        {
            var bytes = new byte[] { 0, 1, 2, 255, 17 };
            string observedName = null;
            byte[] observedBody = null;
            using (var server = new TestServer(async context =>
            {
                observedName = ReadUtf8QueryValue(context.Request.Url.Query, "name");
                using (var memory = new MemoryStream())
                {
                    await context.Request.InputStream.CopyToAsync(memory);
                    observedBody = memory.ToArray();
                }
                context.Response.StatusCode = 201;
                await WriteResponse(context, "Uploaded");
            }))
            using (var temp = new TempDirectory())
            {
                var source = Path.Combine(temp.Path, "photo & notes_日本.jpg");
                File.WriteAllBytes(source, bytes);
                var client = new PcConnectClient("127.0.0.1", "123456", server.Port);
                await client.UploadFileAsync(source, null, CancellationToken.None);
                Assert.AreEqual("photo & notes_日本.jpg", observedName);
                CollectionAssert.AreEqual(bytes, observedBody);
            }
        }

        [TestMethod]
        public async Task ListFilesParsesNamesAndSizes()
        {
            using (var server = new TestServer(async context =>
            {
                context.Response.ContentType = "application/json";
                await WriteResponse(context, "[{\"name\":\"report & plan.pdf\",\"size\":1234,\"url\":\"/ignored\"}]");
            }))
            {
                var client = new PcConnectClient("127.0.0.1", "654321", server.Port);
                var files = await client.ListFilesAsync(CancellationToken.None);
                Assert.AreEqual(1, files.Count);
                Assert.AreEqual("report & plan.pdf", files[0].Name);
                Assert.AreEqual(1234L, files[0].Size);
            }
        }

        [TestMethod]
        public async Task DownloadStreamsToUniqueDestinationName()
        {
            var payload = Encoding.UTF8.GetBytes("Ray-X transfer test payload");
            using (var server = new TestServer(async context =>
            {
                context.Response.StatusCode = 200;
                context.Response.ContentType = "application/octet-stream";
                context.Response.ContentLength64 = payload.Length;
                await context.Response.OutputStream.WriteAsync(payload, 0, payload.Length);
                context.Response.Close();
            }))
            using (var temp = new TempDirectory())
            {
                File.WriteAllText(Path.Combine(temp.Path, "sample.txt"), "keep existing");
                var client = new PcConnectClient("127.0.0.1", "123456", server.Port);
                var result = await client.DownloadFileAsync(new PhoneFile("sample.txt", payload.Length), temp.Path, null, CancellationToken.None);
                Assert.AreEqual("sample (1).txt", Path.GetFileName(result));
                CollectionAssert.AreEqual(payload, File.ReadAllBytes(result));
                Assert.AreEqual("keep existing", File.ReadAllText(Path.Combine(temp.Path, "sample.txt")));
            }
        }

        [TestMethod]
        public async Task DownloadRenamesReservedWindowsDeviceNames()
        {
            var payload = Encoding.UTF8.GetBytes("safe device name");
            using (var server = new TestServer(async context =>
            {
                context.Response.StatusCode = 200;
                context.Response.ContentLength64 = payload.Length;
                await context.Response.OutputStream.WriteAsync(payload, 0, payload.Length);
                context.Response.Close();
            }))
            using (var temp = new TempDirectory())
            {
                var client = new PcConnectClient("127.0.0.1", "123456", server.Port);
                var result = await client.DownloadFileAsync(new PhoneFile("CON.txt", payload.Length), temp.Path, null, CancellationToken.None);
                Assert.AreEqual("_CON.txt", Path.GetFileName(result));
                CollectionAssert.AreEqual(payload, File.ReadAllBytes(result));
            }
        }

        [TestMethod]
        public async Task InterruptedDownloadDoesNotLeavePartialOrFinalFile()
        {
            using (var server = new TestServer(async context =>
            {
                context.Response.StatusCode = 200;
                context.Response.ContentLength64 = 100;
                await context.Response.OutputStream.WriteAsync(new byte[] { 1, 2, 3 }, 0, 3);
                context.Response.OutputStream.Flush();
                context.Response.Abort();
            }))
            using (var temp = new TempDirectory())
            {
                var client = new PcConnectClient("127.0.0.1", "123456", server.Port);
                var failed = false;
                try
                {
                    await client.DownloadFileAsync(new PhoneFile("broken.bin", 100), temp.Path, null, CancellationToken.None);
                }
                catch (Exception ex)
                {
                    failed = ex is IOException || ex is WebException || ex is InvalidOperationException;
                }
                Assert.IsTrue(failed, "An incomplete download must fail.");
                Assert.AreEqual(0, Directory.GetFiles(temp.Path).Length);
            }
        }

        private static string ReadUtf8QueryValue(string query, string key)
        {
            foreach (var part in (query ?? string.Empty).TrimStart('?').Split('&'))
            {
                var pair = part.Split(new[] { '=' }, 2);
                if (pair.Length == 2 && pair[0] == key)
                    return Uri.UnescapeDataString(pair[1].Replace("+", " "));
            }
            return null;
        }

        private static async Task WriteResponse(HttpListenerContext context, string body)
        {
            var bytes = Encoding.UTF8.GetBytes(body);
            context.Response.ContentLength64 = bytes.Length;
            await context.Response.OutputStream.WriteAsync(bytes, 0, bytes.Length);
            context.Response.Close();
        }

        private sealed class TestServer : IDisposable
        {
            private readonly HttpListener _listener = new HttpListener();
            private readonly Task _worker;
            public int Port { get; private set; }

            public TestServer(Func<HttpListenerContext, Task> handler)
            {
                var probe = new TcpListener(IPAddress.Loopback, 0);
                probe.Start();
                Port = ((IPEndPoint)probe.LocalEndpoint).Port;
                probe.Stop();
                _listener.Prefixes.Add("http://127.0.0.1:" + Port + "/");
                _listener.Start();
                _worker = Task.Run(async () =>
                {
                    try
                    {
                        var context = await _listener.GetContextAsync();
                        await handler(context);
                    }
                    catch (HttpListenerException) { }
                    catch (ObjectDisposedException) { }
                });
            }

            public void Dispose()
            {
                _listener.Close();
                try { _worker.Wait(TimeSpan.FromSeconds(2)); } catch { }
            }
        }

        private sealed class TempDirectory : IDisposable
        {
            public string Path { get; private set; }
            public TempDirectory() { Path = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "RayXTests-" + Guid.NewGuid().ToString("N")); Directory.CreateDirectory(Path); }
            public void Dispose() { try { Directory.Delete(Path, true); } catch { } }
        }
    }
}
