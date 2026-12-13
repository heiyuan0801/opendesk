import type { PolicyText, SitePolicyKind } from "@/lib/api/endpoints";

export const heykefuPolicyDrafts: Partial<Record<string, Record<SitePolicyKind, PolicyText>>> = {
  "zh-CN": {
    privacy: {
      title: "HeyKefu 隐私政策",
      body: `生效日期：【生效日期】
运营主体：【运营主体法定全称】

适用范围
本政策适用于 HeyKefu 官网和托管的在线客服服务。我们处理账户、网站访问和账单信息以提供和管理服务。企业客户使用工作区处理终端客户信息时，企业客户负责告知其终端客户，并决定相关处理的目的和方式。HeyKefu 根据企业客户的指示和双方约定处理工作区数据。

我们处理的信息
我们可能处理账户姓名、邮箱、工作区和成员信息、登录与设备记录、账单资料、交易编号及你发给客服的信息。根据客户启用的功能，工作区数据还可能包括访客消息、支持邮件、工单、附件、联系人及知识库内容。网站和应用会使用会话 Cookie 保存登录状态，并可保存语言或界面偏好。

处理目的与服务商
我们使用这些信息来开通和运行服务、同步已授权的渠道、保护账户、处理订单和退款、提供客服以及履行适用义务。托管、邮件、支付和已启用的集成服务商会处理提供相应功能所需的信息。使用 AI 翻译、回复或其他 AI 功能时，相关内容可能发送给该工作区选择或平台配置的模型服务商。企业客户应根据其业务要求选择服务商及处理设置。

支付信息
Stripe 托管的支付页面接收完整银行卡信息和安全码。HeyKefu 使用 Stripe 返回的账单资料、付款状态、交易编号和遮蔽后的付款方式信息管理订阅、对账、处理退款及识别可疑交易。其他付款方式由结账时显示的相应服务商处理。

保存、安全与跨境处理
我们根据服务需要、安全记录及适用的会计、税务和法律义务确定保存期限。服务使用访问控制和加密传输保护信息。服务商可能在你所在地区之外处理相关信息，并在适用规则要求时采取相应的传输保障措施。

你的选择与权利
你可以在账户或工作区设置中管理相应资料。关于访问、更正、删除、导出或其他适用的隐私权利，请通过本页所列客服邮箱联系我们。我们可能核实身份、权限及请求范围。若你的信息由某家使用 HeyKefu 的企业提供，请先联系该企业处理其工作区数据。政策更新时，我们会在本页标注新的生效日期。`,
    },
    terms: {
      title: "HeyKefu 服务条款",
      body: `生效日期：【生效日期】
运营主体：【运营主体法定全称】

服务与账户
HeyKefu 为团队提供托管在线客服服务，包括网站聊天、共享支持邮箱、工单、知识库、自动化和可选 AI 功能。创建工作区、接受邀请或代表组织购买服务时，请确保你拥有相应权限。请妥善保管登录凭据，并及时管理工作区成员的访问权限。

套餐、费用与开通
购买前可在结账页核对套餐、计费周期、席位数量、实际结算币种、适用税费和应付金额。支付服务商确认付款后，数字服务开通到对应的工作区。可用的功能和配额以已购买套餐和订单为准。人民币预付套餐在结账页列出的期限内使用，到期后可重新购买。

订阅、试用与优惠
自动续费套餐按结账时选定的周期及适用席位计费。试用期限、续费价格、开始扣费的日期和优惠适用条件会在下单时告知。试用或优惠结束后，若订阅仍有效，则按下单时披露的价格及周期收费。席位及套餐变更产生的价格调整按账单页面所示方式执行。

取消、AI 额度与退款
如需停止自动续费，请在下次扣款前通过「设置 → 套餐和账单 → 管理账单」进入 Stripe 门户取消，也可在无法进入管理页面时联系支持。取消的具体生效时间以确认页面为准。手动充值的 AI 额度用于 HeyKefu 内的 AI 功能，工作区先消耗套餐月度额度。开启自动充值后，系统按你选择的条件和金额扣款，你可随时在账单设置中关闭后续充值。既有订单的退款和争议处理见《退款、取消与数字交付政策》。

内容、渠道与合理使用
客户保有对其提交内容的权利，并授权我们按提供、维护及保护服务所需的范围处理该内容。请仅接入你有权管理的邮箱、消息渠道和 AI 服务，确保你有权上传或处理有关信息。请勿使用服务发送钓鱼、恶意软件、垃圾消息，或以未经授权的方式访问他人的数据和系统。我们可采取必要措施处理滥用、欠费或法律要求。

条款更新与联系
条款或服务条件更新时，我们会按适用要求告知。账单、账户和服务问题可通过本页所列客服邮箱联系。你的适用法定权利继续有效。`,
    },
    refund: {
      title: "HeyKefu 退款、取消与数字交付政策",
      body: `生效日期：【生效日期】

数字服务交付
Stripe 或结账页所列的支付服务商确认付款后，相应订阅、预付使用期或 AI 充值额度会同步至购买时所选的 HeyKefu 工作区。付款仍在确认时，请在账单页面查看状态。已扣款且服务或额度长时间未显示时，请联系支持并提供订单编号。

取消试用、订阅或自动充值
工作区所有者或管理员可以在「设置 → 套餐和账单 → 管理账单」进入 Stripe 门户。要避免试用转为付费或下一周期续费，请在下次扣款前完成取消，并核对所显示的生效时间。无法访问账单页面时，请在扣款前通过本页所列邮箱联系支持。预付套餐按购买时说明的使用期到期。AI 自动充值可在账单设置中关闭。

可受理的退款情况
如出现重复扣款、计费错误、付款后服务无法开通，或按订单条款或适用法律应予退款，可联系支持申请。我们会核对交易并根据实际情况处理全额或部分退款。取消之后若需退回已经发生的一笔扣款，请另行提交退款申请。订阅的未使用时段与 AI 额度，按上述情形、订单条款与适用法律处理。

申请方式、时间与到账
请通过本页所列客服邮箱发送账户邮箱、工作区名称、订单或发票编号、扣款日期、金额及申请原因。请勿发送完整银行卡号或安全码。发现问题后请尽快提交。订单或适用法律另有申请期限的，按该期限执行。收到资料齐全的申请后，我们通常在【退款审核工作日数】个工作日内回复审核结果。获批后退款原则上退回原付款方式。Stripe 卡支付退款发起后，银行通常约需 5 至 10 个工作日入账，具体时间由发卡行或支付服务商决定。

支付争议
如果账单有疑问，请先联系我们核对。已经向银行或付款机构提出争议时，也请告知支持团队以便跟进同一笔付款。你的适用法定权利继续有效。`,
    },
    contact: {
      title: "联系 HeyKefu",
      body: `运营主体：【与 Stripe 商户资料一致的法定全称】
公开业务地址：【如适用，填写可公开的地址】
其他联系渠道：【填写可公开的业务电话或在线客服入口】

关于账户、套餐、服务开通、取消、退款或隐私请求，请使用本页所列的客服邮箱。为便于核对，联系时可以附上你的工作区名称和订单或发票编号。请勿发送密码、验证码、完整银行卡号或安全码。`,
    },
  },
  en: {
    privacy: {
      title: "HeyKefu Privacy Policy",
      body: `Effective date: [Effective date]
Operator: [Legal name of the business]

Scope
This policy covers the HeyKefu website and hosted customer support service. We process account, website and billing information to operate and administer the service. Where a business uses a workspace to handle its end users' information, that business is responsible for informing its end users and determining how and why it handles their information. HeyKefu handles workspace data under the business's instructions and the terms agreed with it.

Information we handle
We may process account names, email addresses, workspace and membership information, sign-in and device records, billing details, transaction references and messages sent to our support team. Depending on the features a customer enables, workspace data may also include visitor messages, support email, tickets, attachments, contact records and knowledge base content. We use session cookies to keep users signed in and may save language or display preferences.

How we use and share information
We use this information to activate and operate the service, sync authorized channels, protect accounts, handle purchases and refunds, provide support and meet applicable obligations. Hosting, email, payment and enabled integration providers process information required for their services. When AI translation, drafting or another AI feature is used, relevant content may be sent to the model provider chosen by the workspace or configured by the platform. Business customers should choose providers and processing settings appropriate for their needs.

Payment information
Stripe receives full card details and security codes on its hosted payment page. HeyKefu uses billing details, payment statuses, transaction references and masked payment information returned by Stripe to manage subscriptions, reconcile transactions, process refunds and detect suspicious payments. Other payment methods are handled by the provider shown at checkout.

Retention, security and transfers
We retain information according to service needs, security record requirements and applicable legal, accounting and tax obligations. We use access controls and encrypted connections to protect information. Service providers may process information outside your region, subject to transfer safeguards where required.

Your choices and rights
You can manage certain information through your account or workspace settings. Use the support email shown on this page to request access, correction, deletion, export or another applicable privacy right. We may verify your identity, authority and the scope of the request. If a business using HeyKefu provided your information, contact that business first about its workspace data. When we revise this policy, we will update its effective date here.`,
    },
    terms: {
      title: "HeyKefu Terms of Service",
      body: `Effective date: [Effective date]
Operator: [Legal name of the business]

Service and accounts
HeyKefu is a hosted customer support service for teams. It includes website chat, a shared support inbox, tickets, a knowledge base, automation and optional AI features. You must have the necessary authority to create or join a workspace or purchase services for an organization. Keep your sign-in credentials secure and manage who can access your workspace.

Plans, charges and activation
Checkout shows the plan, billing interval, seat quantity, transaction currency, applicable taxes and amount due before you pay. Your digital service is activated for the selected workspace once the payment provider confirms payment. The plan and order determine your features and limits. A prepaid CNY plan runs for the period shown at checkout and can be purchased again after it expires.

Subscriptions, trials and promotions
Recurring subscriptions are billed on the selected schedule for the applicable seats. The purchase flow shows relevant trial dates, renewal prices, the first billing date and any promotion conditions. Once a trial or promotion ends, an active subscription is billed at the price and frequency disclosed when you ordered. Seat and plan adjustments are applied as shown in your billing settings.

Cancellation, AI usage and refunds
To stop renewal, cancel before the next charge in the Stripe portal through Settings → Plan and billing → Manage billing. Contact support if you cannot access the portal. The confirmation shows when the cancellation takes effect. Purchased AI usage is spent on HeyKefu AI features after the monthly allowance. If you enable auto-recharge, the amount and conditions you select apply to future charges. You can turn off future recharges in billing settings. For existing charges, see the Refund, Cancellation and Digital Delivery Policy.

Content, integrations and acceptable use
Customers retain their rights in the content they provide and authorize us to process it as needed to provide, maintain and protect the service. Connect only accounts, channels and AI services you are authorized to manage. You must have permission to upload and process the information you submit. Do not use the service for phishing, malware, spam or unauthorized access to other people's data or systems. We may take appropriate action to address abuse, overdue payment or legal requirements.

Changes and contact
We will communicate changes to terms or service conditions where required. Use the support email shown on this page for account, billing and service questions. Your applicable statutory rights continue to apply.`,
    },
    refund: {
      title: "HeyKefu Refund, Cancellation and Digital Delivery Policy",
      body: `Effective date: [Effective date]

Digital delivery
After Stripe or the payment provider shown at checkout confirms payment, the subscription, prepaid term or purchased AI usage is applied to the HeyKefu workspace selected during purchase. While payment is being confirmed, you can check its status in billing settings. If you were charged and the service or balance remains unavailable, contact support with your order reference.

Canceling a trial, subscription or auto-recharge
A workspace owner or administrator can open the Stripe portal through Settings → Plan and billing → Manage billing. To avoid a trial conversion or renewal charge, cancel before the next billing date and check the effective date shown in the confirmation. If you cannot access the billing page, email support before the next charge. A prepaid plan expires at the end of the term disclosed when purchased. You can stop future AI auto-recharges in billing settings.

Refund eligibility
Contact support about duplicate charges, billing errors, failure to activate a paid service or a refund owed under your order terms or applicable law. We review the payment and may issue a full or partial refund as appropriate. After canceling, submit a separate refund request for any existing charge you want us to review. Unused subscription time and AI usage balances are handled according to these conditions, the order terms and applicable law.

How to request a refund and when it arrives
Email the support address shown on this page with your account email, workspace name, order or invoice reference, charge date, amount and reason. Keep full card numbers and security codes private. Contact us promptly after identifying a problem. Any deadline in the order terms or applicable law still applies. We generally respond within [Business days to review a complete refund request] business days once we have the information we need. Approved refunds generally go back to the original payment method. After a Stripe card refund is initiated, banks typically take approximately 5 to 10 business days to post it. The timing depends on the issuer or payment provider.

Payment disputes
Please contact us to investigate an unexpected charge. If you have already opened a dispute with your bank or payment provider, let our support team know so it can track the same payment. Your applicable statutory rights continue to apply.`,
    },
    contact: {
      title: "Contact HeyKefu",
      body: `Operator: [Legal business name used in Stripe]
Public business address: [Public address, if applicable]
Another way to reach us: [Public support phone or live chat link]

Use the support email shown below for account, plan, activation, cancellation, refund or privacy questions. Include your workspace name and order or invoice reference when helpful. Keep passwords, verification codes, full card numbers and security codes private.`,
    },
  },
};
