using System.Net;
using System.Net.Sockets;
using System.Text;
using TrackFerry.CoreBridge.Data;
using TrackFerry.CoreBridge.Mv;
using Xunit;

namespace TrackFerry.Desktop.Tests;

/// <summary>管理员管理 MV：旧服务端不显示，保存后先刷新再等扫描结果。</summary>
public sealed class MvAdminTests : IDisposable
{
    private readonly HttpListener _listener = new();
    private readonly string _url;
    private int _status = 404;
    private string _body = """{"error":"not_found","message":"没有这个接口"}""";

    public MvAdminTests()
    {
        using var probe = new TcpListener(IPAddress.Loopback, 0);
        probe.Start();
        _url = $"http://127.0.0.1:{((IPEndPoint)probe.LocalEndpoint).Port}";
        probe.Stop();
        _listener.Prefixes.Add(_url + "/");
        _listener.Start();
        _ = Task.Run(async () =>
        {
            while (_listener.IsListening)
            {
                HttpListenerContext context;
                try { context = await _listener.GetContextAsync(); } catch { return; }
                context.Response.StatusCode = _status;
                context.Response.OutputStream.Write(Encoding.UTF8.GetBytes(_body));
                context.Response.Close();
            }
        });
    }

    public void Dispose() => _listener.Close();

    [Fact]
    public async Task OldServerWithoutMvFolderEndpointIsUnsupported()
    {
        using var api = new HttpTrackFerryApiClient(_url, "device-token");
        var old = await api.GetMvFoldersAsync();
        Assert.False(old.Supported);
        Assert.Null(old.State);

        _status = 200;
        _body = """{"folders":[{"dir":"/clips","videos":2}],"auto":[{"dir":"/music","videos":1,"error":"missing"}],"scanning":true}""";
        var current = await api.GetMvFoldersAsync();
        Assert.True(current.Supported);
        Assert.True(current.State!.Scanning);
        Assert.Equal(new MvFolderInfo("/clips", 2), Assert.Single(current.State.Folders));
        Assert.Equal("missing", Assert.Single(current.State.Auto).Error);
    }

    [Fact]
    public async Task SavingMvFoldersRefreshesImmediatelyAndAfterScan()
    {
        var refreshes = 0;
        var asked = 0;
        var scanning = new MvFoldersState([new MvFolderInfo("/clips", 0)], [], [], true);
        var done = new MvFoldersState([new MvFolderInfo("/clips", 2)], [], [], false);
        var finished = new TaskCompletionSource<MvFoldersState>(TaskCreationOptions.RunContinuationsAsynchronously);
        using var watch = new MvFolderWatch(async ct =>
        {
            Interlocked.Increment(ref asked);
            await Task.Yield();
            return new MvFoldersAnswer(done, true, "");
        }, () => Interlocked.Increment(ref refreshes), [TimeSpan.FromMilliseconds(5)]);
        watch.Updated += state => { if (!state.Scanning) finished.TrySetResult(state); };

        watch.Feed(scanning, saved: true);
        Assert.Equal(1, Volatile.Read(ref refreshes));
        var final = await finished.Task.WaitAsync(TimeSpan.FromSeconds(5));
        Assert.Equal(2, Assert.Single(final.Folders).Videos);
        Assert.Equal(2, Volatile.Read(ref refreshes));
        Assert.False(watch.Waiting);
        Assert.Equal(1, Volatile.Read(ref asked));
    }
}
