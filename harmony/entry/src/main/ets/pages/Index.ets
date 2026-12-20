import { MediaRepository, MediaCard, SourceConfig } from '../service/MediaRepository';

@Entry
@Component
struct Index {
  @State activeTab: number = 0;
  @State keyword: string = '';
  @State sources: Array<SourceConfig> = [];
  @State cards: Array<MediaCard> = [];
  @State message: string = '已准备好，选择一个媒体源开始浏览';

  aboutToAppear(): void {
    this.sources = MediaRepository.listSources();
    this.cards = MediaRepository.featured();
  }

  private showHome(): void {
    this.activeTab = 0;
    this.cards = MediaRepository.search(this.keyword);
  }

  private showSources(): void {
    this.activeTab = 1;
  }

  private showSettings(): void {
    this.activeTab = 2;
  }

  private search(): void {
    this.cards = MediaRepository.search(this.keyword);
    this.message = this.keyword.length > 0 ? '已在本地索引中筛选，接入网络源后可扩展为远程搜索' : '显示推荐内容';
  }

  @Builder
  private topBar() {
    Row() {
      Text('TVBox').fontSize(28).fontWeight(FontWeight.Bold).fontColor(Color.White);
      Blank();
      Text('鸿蒙原生预览').fontSize(14).fontColor('#AFC5E8');
    }
    .width('100%').height(58).padding({ left: 22, right: 22 })
    .backgroundColor('#10243E');
  }

  @Builder
  private navBar() {
    Row({ space: 10 }) {
      Button('首页').onClick(() => this.showHome()).backgroundColor(this.activeTab === 0 ? '#2E7CF6' : '#203955');
      Button('源管理').onClick(() => this.showSources()).backgroundColor(this.activeTab === 1 ? '#2E7CF6' : '#203955');
      Button('设置').onClick(() => this.showSettings()).backgroundColor(this.activeTab === 2 ? '#2E7CF6' : '#203955');
    }
    .width('100%').padding({ left: 22, right: 22, top: 10, bottom: 10 })
    .backgroundColor('#10243E');
  }

  @Builder
  private homePanel() {
    Column({ space: 14 }) {
      Row() {
        TextInput({ placeholder: '搜索片名、类型或源名称', text: this.keyword })
          .layoutWeight(1).height(46)
          .onChange((value: string) => { this.keyword = value; });
        Button('搜索').margin({ left: 10 }).onClick(() => this.search());
      }.width('100%');

      Text(this.message).fontSize(14).fontColor('#65748B').width('100%');

      ForEach(this.cards, (card: MediaCard) => {
        Row({ space: 14 }) {
          Column() {
            Text(card.cover).fontSize(22).fontWeight(FontWeight.Bold).fontColor(Color.White);
          }.width(76).height(54).justifyContent(FlexAlign.Center).backgroundColor('#3768A8').borderRadius(8);
          Column({ space: 5 }) {
            Text(card.title).fontSize(19).fontWeight(FontWeight.Medium).fontColor('#162235');
            Text(card.subtitle).fontSize(14).fontColor('#65748B');
            Text('来源：' + card.source).fontSize(12).fontColor('#8794A7');
          }.alignItems(HorizontalAlign.Start).layoutWeight(1);
          Button('播放').onClick(() => {
            this.message = '已选择《' + card.title + '》，播放服务将在下一阶段接入 AVPlayer';
          });
        }
        .width('100%').padding(14).backgroundColor(Color.White).borderRadius(12);
      }, (card: MediaCard) => card.title);
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private sourcePanel() {
    Column({ space: 14 }) {
      Text('媒体源管理').fontSize(24).fontWeight(FontWeight.Bold).fontColor('#162235');
      Text('源地址只接受 HTTPS；接入网络层后将提供超时、重试和状态检查。').fontSize(14).fontColor('#65748B');
      ForEach(this.sources, (source: SourceConfig) => {
        Row() {
          Column({ space: 4 }) {
            Text(source.name).fontSize(18).fontColor('#162235');
            Text(source.url.length > 0 ? source.url : '尚未配置地址').fontSize(13).fontColor('#65748B');
          }.alignItems(HorizontalAlign.Start).layoutWeight(1);
          Text(source.status).fontSize(13).fontColor(source.enabled ? '#1D8A55' : '#9A6A00');
        }.width('100%').padding(16).backgroundColor(Color.White).borderRadius(12);
      }, (source: SourceConfig) => source.name);
      Button('添加 HTTPS 源').width('100%').onClick(() => {
        this.message = '下一步：打开原生源编辑页并保存到 Preferences';
      });
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private settingsPanel() {
    Column({ space: 14 }) {
      Text('设置').fontSize(24).fontWeight(FontWeight.Bold).fontColor('#162235');
      Row() {
        Column({ space: 4 }) {
          Text('流畅优先').fontSize(18).fontColor('#162235');
          Text('为低带宽设备优先选择较低码率轨道').fontSize(13).fontColor('#65748B');
        }.alignItems(HorizontalAlign.Start).layoutWeight(1);
        Toggle({ type: ToggleType.Switch, isOn: true });
      }.width('100%').padding(16).backgroundColor(Color.White).borderRadius(12);
      Row() {
        Column({ space: 4 }) {
          Text('后台检查').fontSize(18).fontColor('#162235');
          Text('仅检查用户已启用的源，不自动运行第三方插件').fontSize(13).fontColor('#65748B');
        }.alignItems(HorizontalAlign.Start).layoutWeight(1);
        Toggle({ type: ToggleType.Switch, isOn: false });
      }.width('100%').padding(16).backgroundColor(Color.White).borderRadius(12);
      Text('HarmonyOS 原生迁移版本 0.1.0').fontSize(13).fontColor('#8794A7');
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  build() {
    Column() {
      this.topBar();
      this.navBar();
      Scroll() {
        Column() {
          if (this.activeTab === 0) {
            this.homePanel();
          } else if (this.activeTab === 1) {
            this.sourcePanel();
          } else {
            this.settingsPanel();
          }
        }.width('100%').padding(22);
      }.layoutWeight(1).backgroundColor('#F2F5F9');
    }.width('100%').height('100%');
  }
}