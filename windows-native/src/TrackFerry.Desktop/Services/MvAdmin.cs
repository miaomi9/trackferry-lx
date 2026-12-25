using Microsoft.UI.Text;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Automation;
using Microsoft.UI.Xaml.Automation.Peers;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media;
using TrackFerry.CoreBridge.Data;
using TrackFerry.CoreBridge.Models;
using TrackFerry.CoreBridge.Mv;
using TrackFerry.Desktop.Controls;
using TrackFerry.Desktop.Design;

namespace TrackFerry.Desktop.Services;

/// <summary>管理员管理 MV：歌曲菜单项、改配窗口、保存后刷新「MV」标。</summary>
internal static class MvAdmin
{
    public static bool WantsMenu(TrackItem track, AppServices services) =>
        services.MvTracks.Has(track.Id) || services.CanSettings && services.MvTracks.AnyVideo;

    /// <summary>歌曲菜单里的 MV 两行：看 MV；管理员还能更换或指定。</summary>
    public static void AddMenuItems(MenuFlyout menu, TrackItem track, AppServices services, XamlRoot? xamlRoot = null)
    {
        var has = services.MvTracks.Has(track.Id);
        if (has)
        {
            var watch = new MenuFlyoutItem { Text = "看 MV" };
            watch.Click += (_, _) => services.MainWindow?.OpenMv(track);
            menu.Items.Add(watch);
        }
        if (services.CanSettings && services.MvTracks.AnyVideo)
        {
            var change = new MenuFlyoutItem { Text = has ? "更换 MV" : "指定 MV" };
            change.Click += (_, _) =>
            {
                var root = xamlRoot ?? services.MainWindow?.Content?.XamlRoot;
                if (root is not null) _ = ShowPickerAsync(root, track);
            };
            menu.Items.Add(change);
        }
    }

    /// <summary>保存后刷新全页的 MV 标和当前开着的 MV 页，并提示一句。</summary>
    public static async Task AfterSavedAsync(AppServices services, TrackItem track, IReadOnlyList<MvItem> items, string message)
    {
        services.MvTracks.Forget(track.Id);
        await services.MvTracks.RefreshAsync();
        services.MvTracks.Remember(track.Id, items);
        if (services.Mv.Show is { } show && show.Track.Id == track.Id)
            await services.Mv.ApplyItemsAsync(items);
        if (message.Length > 0) services.MainWindow?.ShowToast(message);
    }

    public static async Task ShowPickerAsync(XamlRoot xamlRoot, TrackItem track)
    {
        var services = AppServices.Instance;
        var api = services.ApiClient as HttpTrackFerryApiClient;
        if (api is null || services.IsSandboxMode)
        {
            services.MainWindow?.ShowToast("当前连接不支持管理 MV。");
            return;
        }
        var palette = services.ThemeManager.CurrentPalette;
        var body = new StackPanel { Spacing = 12 };
        var mineSection = new StackPanel { Spacing = 8 };
        var resultSection = new StackPanel { Spacing = 8 };
        var search = new TextBox
        {
            PlaceholderText = "按文件名找", MaxLength = 100, IsSpellCheckEnabled = false,
            Text = track.Title, Foreground = new SolidColorBrush(palette.Ink),
        };
        AutomationProperties.SetName(search, "按文件名找视频");
        var errorText = new TextBlock
        {
            Foreground = new SolidColorBrush(palette.Bad), TextWrapping = TextWrapping.Wrap,
            Visibility = Visibility.Collapsed,
        };
        AutomationProperties.SetLiveSetting(errorText, AutomationLiveSetting.Assertive);
        var footer = new StackPanel
        {
            Orientation = Orientation.Horizontal, Spacing = 10, Visibility = Visibility.Collapsed,
        };
        body.Children.Add(mineSection);
        body.Children.Add(new TextBlock
        {
            Text = "换成别的视频", FontSize = 13, FontWeight = FontWeights.SemiBold,
            Foreground = new SolidColorBrush(palette.Ink),
        });
        body.Children.Add(search);
        body.Children.Add(errorText);
        body.Children.Add(resultSection);

        var root = new StackPanel { Spacing = 12 };
        root.Children.Add(new ScrollViewer
        {
            Content = body,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            MaxHeight = Math.Min(460, Math.Max(220, xamlRoot.Size.Height * 0.58)),
        });
        root.Children.Add(footer);
        var dialog = new ContentDialog
        {
            Title = $"《{track.Title}》的 MV",
            Content = root,
            CloseButtonText = "关闭",
            DefaultButton = ContentDialogButton.Close,
            XamlRoot = xamlRoot,
            RequestedTheme = palette.IsDark ? ElementTheme.Dark : ElementTheme.Light,
            Foreground = new SolidColorBrush(palette.Ink),
            BorderBrush = new SolidColorBrush(palette.Line),
            CornerRadius = DialogLook.Corner,
        };
        dialog.Resources["ContentDialogSeparatorBorderBrush"] = new SolidColorBrush(palette.Line);
        dialog.Resources["ContentDialogMinWidth"] = Math.Min(560d, Math.Max(0d, xamlRoot.Size.Width - 48d));

        IReadOnlyList<MvItem>? mine = null;
        IReadOnlyList<MvItem> foundItems = [];
        var foundTotal = 0;
        var found = false;
        var busy = false;
        var searchVersion = 0;
        var poolCts = new CancellationTokenSource();

        TextBlock Heading(string text) => new()
        {
            Text = text, FontSize = 13, FontWeight = FontWeights.SemiBold,
            Foreground = new SolidColorBrush(palette.Ink),
        };

        Button RowButton(string title, string sub, bool bad, Action act)
        {
            var stack = new StackPanel { Spacing = 2 };
            stack.Children.Add(new TextBlock
            {
                Text = title, FontSize = 14, Foreground = new SolidColorBrush(palette.Ink),
                TextTrimming = TextTrimming.CharacterEllipsis,
            });
            stack.Children.Add(new TextBlock
            {
                Text = sub, FontSize = 11.5, TextWrapping = TextWrapping.Wrap,
                Foreground = new SolidColorBrush(bad ? palette.Bad : palette.Ink2),
            });
            var button = new Button
            {
                Content = stack,
                HorizontalAlignment = HorizontalAlignment.Stretch,
                HorizontalContentAlignment = HorizontalAlignment.Stretch,
                Padding = new Thickness(12, 8, 12, 8),
                CornerRadius = new CornerRadius(10),
                Background = new SolidColorBrush(palette.Elevated),
                BorderBrush = new SolidColorBrush(palette.Line),
                BorderThickness = new Thickness(1),
                Foreground = new SolidColorBrush(palette.Ink),
                IsEnabled = !busy,
            };
            AutomationProperties.SetName(button, $"{title}，{sub}");
            button.Click += (_, _) => act();
            return button;
        }

        Button FooterButton(string text, Action act)
        {
            var button = new Button
            {
                Content = text,
                Style = Application.Current.Resources["TfSecondaryButtonStyle"] as Style,
                IsEnabled = !busy,
            };
            button.Click += (_, _) => act();
            return button;
        }

        static string FactsText(MvItem item, bool bad) =>
            string.Join(" · ", new[] { MvRules.Facts(item), bad ? "这台电脑放不了" : "" }.Where(x => x.Length > 0));

        void SetError(string text)
        {
            errorText.Text = text;
            errorText.Visibility = text.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        void RenderMine()
        {
            mineSection.Children.Clear();
            if (mine is not { Count: > 0 } list) return;
            mineSection.Children.Add(Heading(list[0].Auto ? "现在用的，自动配上" : "现在用的，手动指定"));
            foreach (var video in list)
            {
                var current = video;
                var bad = services.MvVerdictOf(current).Fit == MvFit.No;
                mineSection.Children.Add(RowButton(current.Name, FactsText(current, bad), bad,
                    () => _ = SaveAsync(current.Id, $"《{track.Title}》的 MV 换成了「{current.Name}」")));
            }
        }

        void RenderResults()
        {
            resultSection.Children.Clear();
            if (!found)
            {
                if (errorText.Text.Length == 0)
                    resultSection.Children.Add(new TextBlock
                    {
                        Text = "正在读取…", FontSize = 12, Foreground = new SolidColorBrush(palette.Ink2),
                    });
                return;
            }
            var on = new HashSet<long>(mine?.Select(v => v.Id) ?? Array.Empty<long>());
            var others = foundItems.Where(v => !on.Contains(v.Id)).ToList();
            foreach (var video in others)
            {
                var current = video;
                var bad = services.MvVerdictOf(current).Fit == MvFit.No;
                resultSection.Children.Add(RowButton(current.Name, FactsText(current, bad), bad,
                    () => _ = SaveAsync(current.Id, $"《{track.Title}》的 MV 换成了「{current.Name}」")));
            }
            if (others.Count == 0)
            {
                var q = search.Text.Trim();
                resultSection.Children.Add(new TextBlock
                {
                    Text = foundTotal == 0 ? "还没有扫到视频。"
                        : q.Length > 0 ? $"没有别的文件名带“{q}”的视频，换个词试试。" : "没有别的视频了。",
                    FontSize = 12, Foreground = new SolidColorBrush(palette.Ink2), TextWrapping = TextWrapping.Wrap,
                });
            }
            if (others.Count >= 50)
                resultSection.Children.Add(new TextBlock
                {
                    Text = "只列出前 50 个，多打几个字能更快找到。",
                    FontSize = 12, Foreground = new SolidColorBrush(palette.Ink3), TextWrapping = TextWrapping.Wrap,
                });
        }

        void RenderFooter()
        {
            footer.Children.Clear();
            footer.Visibility = mine is null ? Visibility.Collapsed : Visibility.Visible;
            if (mine is null) return;
            if (mine.Count > 0)
                footer.Children.Add(FooterButton("不要 MV", () => _ = SaveAsync(0, $"《{track.Title}》不再显示 MV")));
            if (!mine.Any(v => v.Auto))
                footer.Children.Add(FooterButton("恢复自动", () => _ = SaveAsync(null, $"《{track.Title}》恢复自动配 MV")));
        }

        void RenderAll()
        {
            RenderMine();
            RenderResults();
            RenderFooter();
        }

        async Task SaveAsync(long? video, string message)
        {
            if (busy) return;
            busy = true;
            search.IsEnabled = false;
            SetError("");
            RenderAll();
            var (ok, items, error) = await api.SetMvAsync(track.Id, video);
            if (!ok)
            {
                busy = false;
                search.IsEnabled = true;
                SetError(error);
                RenderAll();
                return;
            }
            busy = false;
            dialog.Hide();
            await AfterSavedAsync(services, track, items, message);
        }

        async Task SearchAsync(string q, bool debounce)
        {
            var version = ++searchVersion;
            poolCts.Cancel();
            poolCts.Dispose();
            poolCts = new CancellationTokenSource();
            var token = poolCts.Token;
            try
            {
                if (debounce) await Task.Delay(220, token);
                var (items, total, error) = await api.GetMvPoolAsync(q, token);
                if (version != searchVersion || token.IsCancellationRequested) return;
                if (error.Length > 0)
                {
                    SetError(error);
                    RenderAll();
                    return;
                }
                foundItems = items;
                foundTotal = total;
                found = true;
                SetError("");
                RenderAll();
            }
            catch (OperationCanceledException) { }
        }

        async Task LoadMineAsync()
        {
            try
            {
                mine = await api.GetMvItemsAsync(track.Id);
                RenderAll();
            }
            catch (Exception error)
            {
                SetError(error.Message);
                RenderAll();
            }
        }

        search.TextChanged += (_, _) =>
        {
            SetError("");
            _ = SearchAsync(search.Text.Trim(), debounce: true);
        };
        dialog.Closing += (_, args) => { if (busy) args.Cancel = true; };
        dialog.Closed += (_, _) =>
        {
            poolCts.Cancel();
            poolCts.Dispose();
        };
        RenderAll();
        _ = LoadMineAsync();
        _ = SearchAsync(search.Text.Trim(), debounce: false);
        try { await dialog.ShowAsync(); }
        catch (Exception error) { services.MainWindow?.ShowToast($"MV 窗口打不开：{error.Message}"); }
    }
}
