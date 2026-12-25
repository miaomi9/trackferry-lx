namespace TrackFerry.CoreBridge.Mv;

/// <summary>问清单的结果。<c>Tracks</c> 是 null 时说明没变或没问到，保持原样。</summary>
public sealed record MvListAnswer(string Tag, IReadOnlyCollection<string>? Tracks, bool HasVideos = false);

/// <summary>
/// 哪些歌有 MV。整份清单一次读回来，之后凭 ETag 问有没有变，不逐首请求。
/// 都在界面线程上用。
/// </summary>
public sealed class MvIndex(Func<string, Task<MvListAnswer>> ask, Func<DateTimeOffset>? now = null)
{
    public static readonly TimeSpan Every = TimeSpan.FromMinutes(5);
    public static readonly TimeSpan AtLeast = TimeSpan.FromSeconds(30);

    private readonly Func<DateTimeOffset> _now = now ?? (() => DateTimeOffset.UtcNow);
    private readonly Dictionary<string, IReadOnlyList<MvItem>> _items = new(StringComparer.Ordinal);
    private HashSet<string> _tracks = new(StringComparer.Ordinal);
    private string _tag = "";
    private DateTimeOffset _asked = DateTimeOffset.MinValue;
    private int _account;
    private bool _anyVideo;

    public event Action? Changed;

    public bool Has(string? track) => track is not null && _tracks.Contains(track);
    /// <summary>扫到过视频（哪怕一首都没配上），管理员菜单才显示「指定 MV」。</summary>
    public bool AnyVideo => _anyVideo;

    /// <summary>离上次问过了多久才再问；窗口激活时间隔短，平时五分钟一次。</summary>
    public Task RefreshAsync(TimeSpan atLeast) => _now() - _asked < atLeast ? Task.CompletedTask : RefreshAsync();

    public async Task RefreshAsync()
    {
        var account = _account;
        _asked = _now();
        MvListAnswer answer;
        try { answer = await ask(_tag); }
        catch { return; } // 暂时连不上：保持原样
        if (account != _account || answer.Tracks is null) return;
        _tag = answer.Tag;
        _items.Clear();
        var anyVideo = answer.HasVideos || answer.Tracks.Count > 0;
        if (_tracks.SetEquals(answer.Tracks) && _anyVideo == anyVideo) return;
        _tracks = new(answer.Tracks, StringComparer.Ordinal);
        _anyVideo = anyVideo;
        Changed?.Invoke();
    }

    /// <summary>换了账号或服务器：上一家的不能留着，正在问的也不算。</summary>
    public void Reset()
    {
        _account++;
        _tag = "";
        _asked = DateTimeOffset.MinValue;
        _items.Clear();
        if (_tracks.Count == 0 && !_anyVideo) return;
        _tracks = new(StringComparer.Ordinal);
        _anyVideo = false;
        Changed?.Invoke();
    }

    /// <summary>一首歌的视频，清单没变就不重问。</summary>
    public async Task<IReadOnlyList<MvItem>> ItemsAsync(string track, Func<string, Task<IReadOnlyList<MvItem>>> read)
    {
        if (_items.TryGetValue(track, out var known)) return known;
        var account = _account;
        var items = await read(track);
        if (account == _account && items.Count > 0) _items[track] = items;
        return items;
    }

    /// <summary>这首的视频打不开或断过：下次重新读。</summary>
    public void Forget(string track) => _items.Remove(track);

    /// <summary>刚保存了这首的 MV，把服务端返回的结果记下，省得打开时再问一次。</summary>
    public void Remember(string track, IReadOnlyList<MvItem> items)
    {
        if (items.Count == 0) _items.Remove(track);
        else _items[track] = items;
    }
}
