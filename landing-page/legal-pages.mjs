// Voice typing on the Mac is in the policy from the first public Mac release that has it. That
// release's commit sets this to true and changes the policy's date.
export const macVoicePublished = false;

const macVoice = {
  en: {
    after: "The Mac and Windows apps",
    section: [
      "Voice typing on the Mac (Beta)",
      "Voice typing on the Mac is a beta feature. NepType turns your speech into text on your Mac. The speech model comes with the app. The microphone is used only while voice typing is active. Your audio is not stored, and it is not sent anywhere."
    ]
  },
  ne: {
    after: "Mac र Windows एप",
    section: [
      "Mac मा बोलेर लेख्ने सुविधा (बिटा)",
      "Mac मा बोलेर लेख्ने सुविधा बिटा चरणमा छ। NepType ले तपाईंको बोलीलाई तपाईंको Mac मै पाठमा बदल्छ। बोली चिन्ने मोडेल एपसँगै आउँछ। बोलेर लेखिरहेको बेला मात्र माइक्रोफोन प्रयोग हुन्छ। तपाईंको आवाज कतै राखिँदैन र कतै पठाइँदैन।"
    ]
  }
};

// The same for voice typing on Android, from the first public Android release that has it. It also
// covers the ranges the Android app sends; the keyboards of other phones do not note them yet.
export const androidVoicePublished = true;

const androidVoice = {
  en: {
    section: [
      "Voice typing on Android (Beta)",
      "Voice typing on Android is a beta feature. NepType turns your speech into text on your phone. The speech model comes with the app. The microphone is used only while voice typing is active. Your audio is not stored, and it is not sent anywhere. App analytics about voice typing contains only counts and ranges, never audio or dictated text."
    ],
    reworded: [
      ["The keyboard notes only the date, and the app sends it with the random installation identifier.",
        "For typing, the keyboard notes only the date. On Android, for voice typing, it also notes the ranges described below. The keyboard sends nothing itself. The app sends these notes with the random installation identifier."],
      ["Nothing is noted about what you typed, how much, at what time or in which app.",
        "Nothing is noted about what you typed or said, at what time or in which app. For typing, how much is not noted either."],
      ["Turning analytics off deletes dates that have not been sent.",
        "Turning analytics off deletes dates and ranges that have not been sent."],
      ["App events exclude typed input and output, suggested words, clipboard contents, text lengths, surrounding text, the names of apps you type in and URLs.",
        "App events exclude typed input and output, dictated words, audio, suggested words, clipboard contents, exact text lengths, surrounding text, the names of apps you type in and URLs. On Android, for voice typing only, the app sends broad ranges, such as “4 to 10 words” or “5 to 15 seconds of speech”, whether the text was kept, edited or removed, and roughly how much of it was changed. It also sends how the dictation ended, how long you waited, the typing mode, the speech model’s version and which voice typing settings were on."]
    ]
  },
  ne: {
    section: [
      "Android मा बोलेर लेख्ने सुविधा (बिटा)",
      "Android मा बोलेर लेख्ने सुविधा बिटा चरणमा छ। NepType ले तपाईंको बोलीलाई तपाईंको फोनमै पाठमा बदल्छ। बोली चिन्ने मोडेल एपसँगै आउँछ। बोलेर लेखिरहेको बेला मात्र माइक्रोफोन प्रयोग हुन्छ। तपाईंको आवाज कतै राखिँदैन र कतै पठाइँदैन। बोलेर लेख्ने सुविधाबारे एपको एनालिटिक्समा गन्ती र मोटामोटी दायरा मात्र हुन्छन्, आवाज वा बोलेको पाठ कहिल्यै हुँदैन।"
    ],
    reworded: [
      ["किबोर्डले मिति मात्र टिप्छ र एपले त्यो मिति अनियमित इन्स्टलेसन परिचायकसँग पठाउँछ।",
        "टाइप गर्दा किबोर्डले मिति मात्र टिप्छ। Android मा बोलेर लेख्दा तल बताइएका मोटामोटी दायरा पनि टिप्छ। किबोर्ड आफैँले केही पठाउँदैन। एपले ती टिपोट अनियमित इन्स्टलेसन परिचायकसँग पठाउँछ।"],
      ["के लेखियो, कति लेखियो, कति बजे वा कुन एपमा लेखियो भन्ने टिपिँदैन।",
        "के लेखियो वा बोलियो, कति बजे र कुन एपमा भन्ने टिपिँदैन। टाइप गर्दा कति लेखियो भन्ने पनि टिपिँदैन।"],
      ["एनालिटिक्स बन्द गर्दा पठाउन बाँकी मिति मेटिन्छन्।",
        "एनालिटिक्स बन्द गर्दा पठाउन बाँकी मिति र दायरा मेटिन्छन्।"],
      ["एपका घटनामा लेखेको वा तयार पाठ, सुझावका शब्द, क्लिपबोर्ड, पाठको लम्बाइ, वरिपरिको पाठ, लेखिरहेको एपको नाम र URL समावेश हुँदैनन्।",
        "एपका घटनामा लेखेको वा तयार पाठ, बोलेका शब्द, आवाज, सुझावका शब्द, क्लिपबोर्ड, पाठको ठ्याक्कै लम्बाइ, वरिपरिको पाठ, लेखिरहेको एपको नाम र URL समावेश हुँदैनन्। Android मा बोलेर लेख्दा मात्र एपले “४ देखि १० शब्द” वा “५ देखि १५ सेकेन्ड” जस्ता मोटामोटी दायरा, पाठ राखियो, सच्याइयो वा हटाइयो, र लगभग कति बदलियो भन्ने पठाउँछ। बोलेर लेख्ने काम कसरी सकियो, कति पर्खनुपर्‍यो, लेखाइको मोड, बोली चिन्ने मोडेलको संस्करण र यसका कुन सेटिङ खुला थिए भन्ने पनि पठाउँछ।"]
    ]
  }
};

// The same for voice typing on iPhone and iPad. Its sentences change those of Android, so it is
// published together with Android or after it, never before.
export const iosVoicePublished = true;

const iosVoice = {
  en: {
    section: [
      "Voice typing on iPhone and iPad (Beta)",
      "Voice typing on iPhone and iPad is a beta feature. The NepType app turns your speech into text on your device. The speech model comes with the app. Your audio is not stored, and it is not sent anywhere. Voice typing needs the microphone and Full Access. The microphone is open during a voice session, which you start. It ends when you turn it off, when you lock the phone, or by itself after 1 hour without dictation. You can choose 5 or 15 minutes instead. If the device has no passcode, locking it may not end the session, so the session then always ends after 5 minutes without dictation. Sound is turned into text only while you dictate, and the rest is dropped at once. If dictated text cannot be inserted, for example because you left the text field, the app keeps it in memory for at most 5 minutes so that you can insert it with a tap. It is never saved. You can also practise voice typing in the NepType app. The microphone is then open only for that one sentence, and its text is not saved or counted. App analytics about voice typing contains only counts and ranges, never audio or dictated text."
    ],
    reworded: [
      ["The keyboard extension works offline, has no analytics code and does not require Full Access.",
        "The keyboard extension works offline and sends nothing itself. Typing does not require Full Access. Voice typing on iPhone and iPad needs the microphone and Full Access."],
      ["it also notes the ranges described below. The keyboard sends nothing itself. The app sends these notes with the random installation identifier.",
        "it also notes the ranges described below. For voice typing on iPhone and iPad, the keyboard and the app work out these ranges on your device, and the keyboard hands its part to the app without saving it. The keyboard sends nothing itself. The app sends the dates and ranges with the random installation identifier."],
      ["Nothing is noted about what you typed or said, at what time or in which app. For typing, how much is not noted either.",
        "Nothing is noted about what you typed or said, or in which app. For typing, how much and at what time are not noted either."],
      ["On Android, for voice typing only, the app sends broad ranges, such as",
        "For voice typing only, the app sends one event per dictation, with broad ranges, such as"],
      ["It also sends how the dictation ended, how long you waited, the typing mode, the speech model’s version and which voice typing settings were on.",
        "It also sends whether the original wording was restored, how the dictation ended and any error code, how long loading and writing took, the typing mode, the speech model’s version and which voice typing settings were on. On iPhone and iPad, the event shows about when you dictated."]
    ]
  },
  ne: {
    section: [
      "iPhone र iPad मा बोलेर लेख्ने सुविधा (बिटा)",
      "iPhone र iPad मा बोलेर लेख्ने सुविधा बिटा चरणमा छ। NepType एपले तपाईंको बोलीलाई तपाईंको उपकरणमै पाठमा बदल्छ। बोली चिन्ने मोडेल एपसँगै आउँछ। तपाईंको आवाज कतै राखिँदैन र कतै पठाइँदैन। बोलेर लेख्न माइक्रोफोन र Full Access दुवै चाहिन्छ। तपाईंले सुरु गरेको भ्वाइस सेसन चलुन्जेल माइक्रोफोन खुला रहन्छ। तपाईंले बन्द गर्दा, फोन लक गर्दा वा १ घण्टासम्म बोलेर नलेख्दा सेसन सकिन्छ। १ घण्टाको सट्टा ५ वा १५ मिनेट पनि छान्न सकिन्छ। उपकरणमा पासकोड छैन भने लक गर्दा सेसन नसकिन सक्छ, त्यसैले त्यस्तोमा ५ मिनेटसम्म बोलेर नलेख्दा सेसन सधैँ सकिन्छ। बोलेर लेख्दाको आवाज मात्र पाठमा बदलिन्छ, बाँकी आवाज तुरुन्तै हटाइन्छ। बोलेर लेखेको पाठ हाल्न मिलेन भने, जस्तै तपाईं लेख्ने ठाउँबाट बाहिर जानुभयो भने, एपले त्यसलाई बढीमा ५ मिनेट मेमोरीमा मात्र राख्छ, ताकि एक थिचाइमा हाल्न सकियोस्। त्यो कहिल्यै सेभ हुँदैन। NepType एपमा बोलेर लेख्ने अभ्यास पनि गर्न सकिन्छ। त्यतिबेला त्यही एउटा वाक्यका लागि मात्र माइक्रोफोन खुल्छ, र त्यसको पाठ न राखिन्छ न गनिन्छ। बोलेर लेख्ने सुविधाबारे एपको एनालिटिक्समा गन्ती र मोटामोटी दायरा मात्र हुन्छन्, आवाज वा बोलेको पाठ कहिल्यै हुँदैन।"
    ],
    reworded: [
      ["किबोर्ड एक्सटेन्सन अफलाइन चल्छ, यसमा एनालिटिक्सको कोड छैन र Full Access चाहिँदैन।",
        "किबोर्ड एक्सटेन्सन अफलाइन चल्छ र आफैँ केही पठाउँदैन। टाइप गर्न Full Access चाहिँदैन। iPhone र iPad मा बोलेर लेख्न भने माइक्रोफोन र Full Access दुवै चाहिन्छ।"],
      ["मोटामोटी दायरा पनि टिप्छ। किबोर्ड आफैँले केही पठाउँदैन। एपले ती टिपोट अनियमित इन्स्टलेसन परिचायकसँग पठाउँछ।",
        "मोटामोटी दायरा पनि टिप्छ। iPhone र iPad मा बोलेर लेख्दा ती दायरा किबोर्ड र एपले उपकरणमै निकाल्छन्, र किबोर्डले आफ्नो भाग कतै नराखी एपलाई दिन्छ। किबोर्ड आफैँले केही पठाउँदैन। एपले ती मिति र दायरा अनियमित इन्स्टलेसन परिचायकसँग पठाउँछ।"],
      ["के लेखियो वा बोलियो, कति बजे र कुन एपमा भन्ने टिपिँदैन। टाइप गर्दा कति लेखियो भन्ने पनि टिपिँदैन।",
        "के लेखियो वा बोलियो र कुन एपमा भन्ने टिपिँदैन। टाइप गर्दा कति लेखियो र कति बजे लेखियो भन्ने पनि टिपिँदैन।"],
      ["Android मा बोलेर लेख्दा मात्र एपले “४ देखि १० शब्द”",
        "बोलेर लेख्दा मात्र एपले हरेक पटकको एउटा घटना पठाउँछ। त्यसमा “४ देखि १० शब्द”"],
      ["र लगभग कति बदलियो भन्ने पठाउँछ। बोलेर लेख्ने काम कसरी सकियो, कति पर्खनुपर्‍यो, लेखाइको मोड, बोली चिन्ने मोडेलको संस्करण र यसका कुन सेटिङ खुला थिए भन्ने पनि पठाउँछ।",
        "र लगभग कति बदलियो भन्ने हुन्छ। सुरुको पाठ फर्काइयो कि फर्काइएन, बोलेर लेख्ने काम कसरी सकियो र त्रुटि भए त्यसको कोड, तयार हुन र लेख्न कति समय लाग्यो, लेखाइको मोड, बोली चिन्ने मोडेलको संस्करण र यसका कुन सेटिङ खुला थिए भन्ने पनि हुन्छ। iPhone र iPad मा बोलेर लेखेको समय पनि त्यसबाट मोटामोटी थाहा हुन्छ।"]
    ]
  }
};

// Word updates in the Android app, from the first public Android release that fetches them. The
// policy must be online before that release is.
export const androidWordUpdatesPublished = true;

const androidWordUpdates = {
  en: {
    after: "Checking for a new version",
    section: [
      "Checking for word fixes",
      "The Android app checks neptype.com about once a day for corrected words and downloads them when there are new ones. This happens in the background or when you open the app, and does not depend on the analytics setting. The request contains no typed text, no app version and nothing that identifies you or your phone. As with any web request, the server receives your IP address. The keyboard never makes this request. It only reads the words the app saved on your device."
    ],
    reworded: [
      ["On Android, Google Play does the check and NepType makes no version request of its own.",
        "On Android, Google Play checks for new app versions, and NepType does not ask for them itself."],
      ["Netlify serves this website and its fonts.",
        "Netlify serves this website, its fonts and the word fixes for the Android app."],
      ["typing mode, app version when known, and the time.",
        "typing mode, app version and word list number when known, and the time."]
    ]
  },
  ne: {
    after: "नयाँ संस्करण आएको छ कि भनेर हेर्ने",
    section: [
      "शब्द सुधार आएको छ कि भनेर हेर्ने",
      "Android एपले दिनको करिब एक पटक neptype.com मा सच्याइएका शब्द आएका छन् कि छैनन् भनेर हेर्छ र नयाँ भए डाउनलोड गर्छ। यो पृष्ठभूमिमा वा एप खोल्दा हुन्छ र एनालिटिक्सको सेटिङमा भर पर्दैन। यो अनुरोधमा लेखेको पाठ, एपको संस्करण वा तपाईं र तपाईंको फोन चिनाउने कुनै कुरा हुँदैन। अन्य वेब अनुरोधमा जस्तै सर्भरले तपाईंको IP ठेगाना पाउँछ। किबोर्डले यो अनुरोध कहिल्यै गर्दैन। एपले फोनमा राखेका शब्द मात्र पढ्छ।"
    ],
    reworded: [
      ["Android मा यो काम Google Play ले गर्छ र NepType आफैँले संस्करणबारे कुनै अनुरोध पठाउँदैन।",
        "Android मा एपको नयाँ संस्करण Google Play ले हेर्छ र NepType आफैँले त्यसबारे सोध्दैन।"],
      ["यो वेबसाइट र फन्टहरू Netlify बाट उपलब्ध हुन्छन्।",
        "यो वेबसाइट, फन्ट र Android एपका शब्द सुधार Netlify बाट उपलब्ध हुन्छन्।"],
      ["थाहा भएमा एपको संस्करण र समय पनि राखिन्छ।",
        "थाहा भएमा एपको संस्करण र शब्द सूचीको नम्बर, र समय पनि राखिन्छ।"]
    ]
  }
};

/** A privacy page's sections, with the daily check for word fixes where it is published. */
export const withWordUpdates = (locale, sections, published = androidWordUpdatesPublished) => {
  if (!published) return sections;
  const {after, section: added, reworded} = androidWordUpdates[locale];
  return sections.flatMap(section => {
    const now = reworded.reduce((texts, [before, then]) => texts.map(text => typeof text === "string" ? text.replace(before, then) : text), section);
    return section[0] === after ? [now, added] : [now];
  });
};

/** A privacy page's sections, with voice typing after the desktop apps where it is published. */
export const privacySections = (locale, sections, macPublished = macVoicePublished, androidPublished = androidVoicePublished, iosPublished = iosVoicePublished) => {
  if (iosPublished && !androidPublished) throw new Error("voice typing on iPhone is published before Android");
  const added = [...(macPublished ? [macVoice[locale].section] : []), ...(androidPublished ? [androidVoice[locale].section] : []), ...(iosPublished ? [iosVoice[locale].section] : [])];
  const reworded = [...(androidPublished ? androidVoice[locale].reworded : []), ...(iosPublished ? iosVoice[locale].reworded : [])];
  return sections.flatMap(section => {
    const now = reworded.reduce((texts, [before, after]) => texts.map(text => typeof text === "string" ? text.replace(before, after) : text), section);
    return section[0] === macVoice[locale].after ? [now, ...added] : [now];
  });
};

export const legalPages = {
  "privacy": {
    "en": {
      "title": "Privacy Policy | NepType",
      "heading": "Privacy Policy",
      "description": "How NepType handles typed text, local drafts, optional iPhone analytics and website analytics, and how to control data collection.",
      "sections": [
        [
          "",
          "Updated December 31, 2026. This policy covers neptype.com and the NepType apps, developed by Anup Dhakal and contributors."
        ],
        [
          "Your typing",
          "NepType converts text on your device. We do not send your typed text, converted output, spelling suggestions or clipboard contents to our analytics provider. You do not need an account to type."
        ],
        [
          "Reports you send",
          "If NepType gives a wrong word, you can choose to send us a report. Nothing is sent until you press Send. The report contains what the form shows: the word you typed, what NepType gave and, if you add them, the right word, your sentence and a comment. It also includes the platform, typing mode, app version when known, and the time. We do not store your name, account, IP address or a device identifier with it. Reports are kept in private storage at Netlify, which hosts this website, and in a private project on GitHub that the public cannot see. We use them only to fix and improve NepType. They are not linked to you, so please leave out names and private details."
        ],
        [
          "The iPhone and iPad keyboard",
          "The keyboard extension works offline, has no analytics code and does not require Full Access. It processes text locally when you use NepType in another app. If you allow Full Access, it notes on your device which days you used it. The app can send those dates as described under Optional app analytics."
        ],
        [
          "The iPhone and iPad companion app",
          "The typing pad saves your current draft, typing mode and spelling preferences on your device. Clear removes the current draft. Copy and Share send the displayed text to the clipboard or the destination you choose. Keep a separate copy of text you want to retain."
        ],
        [
          "My words on the phone apps",
          "The words you add to My words stay on your phone. NepType does not send them anywhere, and they are not included in phone backups. A new phone starts with an empty list."
        ],
        [
          "Shortcuts on the phone apps",
          "The shortcuts you save, with their labels and texts, stay on your phone. NepType does not send them anywhere, and they are not included in phone backups. A new phone starts with an empty list. The keyboard does not show them in password fields."
        ],
        [
          "Optional app analytics",
          "The companion app uses PostHog to understand which features people use and to find performance problems. Analytics is enabled by default. You can turn off “Share anonymous usage analytics” in Help. The keyboard extension remains offline regardless of this setting."
        ],
        [
          "",
          "App analytics also counts the days the NepType keyboard was used on iPhone, iPad and Android. The keyboard notes only the date, and the app sends it with the random installation identifier. Nothing is noted about what you typed, how much, at what time or in which app. Turning analytics off deletes dates that have not been sent."
        ],
        [
          "",
          "App analytics includes a random installation identifier, app opens and feature-use events, coarse conversion timings, and numeric crash and performance summaries provided by iOS. We use it to improve the app. We do not attach a name, email address, account or advertising identifier. We do not use this data for advertising or tracking across other companies’ apps and websites."
        ],
        [
          "",
          "App events exclude typed input and output, suggested words, clipboard contents, text lengths, surrounding text, the names of apps you type in and URLs. Session recording, automatic input capture and location enrichment are disabled. Turning analytics off stops new collection; a request already in progress may finish. Previously queued events may be sent if you turn analytics on again."
        ],
        [
          "Checking for a new version",
          "The phone apps check whether the app store has a newer version of NepType, so they can tell you about it. This happens when you open the app and does not depend on the analytics setting. The iPhone and iPad app asks Apple’s public lookup service, and after an answer it waits a day before asking again. NepType adds only its own public app ID, never typed text or anything that identifies you. As with any web request, Apple receives your IP address and standard connection details, such as the app and system version and your language. On Android, Google Play does the check and NepType makes no version request of its own. The keyboards never contact an app store. They only read a note the app leaves on your device."
        ],
        [
          "The Mac and Windows apps",
          "The desktop typing pads process text offline without accounts or telemetry. They save the current draft, typing mode and selected spellings locally. Clear removes draft text."
        ],
        [
          "The browser typing pad",
          "The website needs a connection to load the typing engine and dictionary. Typing then runs in your browser. The browser pad does not save drafts between page loads, so copy text you want to keep before closing or reloading it."
        ],
        [
          "Website analytics",
          "Website analytics starts automatically without an Allow/Decline prompt, unless you previously turned it off or your browser sends a privacy signal. You can turn it off through Analytics settings in the footer or on this page. Your choice is saved in this browser. Typing and copying work without analytics. We also respect Do Not Track and Global Privacy Control. Google Analytics uses cookies to count browsers and page visits. It may also record standard session and engagement measurements. PostHog counts page visits and coarse feature-use events with a random identifier for the current page. Its identifier and metadata are not retained between page loads. We send only known public page paths and reviewed search-engine origins. URL queries, fragments, other referring URLs, typed text, output, selected words, clipboard contents, form values and site-search terms are excluded. Automatic enhanced measurement, advertising personalization, Google Signals and session recording are disabled. Turning analytics off stops new measurement and removes this site’s Google Analytics cookies; a request already in progress may finish."
        ],
        [
          "Service providers and storage",
          "Netlify serves this website and its fonts. When website analytics is enabled, Google and PostHog process the website measurement described above, including browser/device and connection information. Requests expose an IP address to the receiving service; reports may include approximate country. Providers may process data outside your country under their own privacy terms. We do not set a user ID or use website analytics for advertising.",
          {
            "links": [
              [
                "Google privacy policy",
                "https://policies.google.com/privacy"
              ],
              [
                "PostHog privacy policy",
                "https://posthog.com/privacy"
              ],
              [
                "Netlify privacy statement",
                "https://www.netlify.com/privacy/"
              ]
            ]
          }
        ],
        [
          "Your choices and questions",
          "You can use NepType without an account, turn off optional analytics and clear locally saved draft text. Analytics already received by a provider is separate from data on your device. For privacy questions or requests about analytics data, contact the project through GitHub. Do not include private typed text in a public issue.",
          {
            "links": [
              [
                "Contact NepType",
                "https://github.com/anuphunt/nep-type/issues"
              ]
            ]
          }
        ],
        [
          "Changes to this policy",
          "We will update this page and its date when our data practices change.",
          {
            "links": [
              [
                "Terms of Service",
                "/terms/"
              ]
            ]
          }
        ]
      ]
    },
    "ne": {
      "title": "गोपनीयता नीति | NepType",
      "heading": "गोपनीयता नीति",
      "description": "NepType मा लेखेको पाठ, स्थानीय मस्यौदा, वैकल्पिक iPhone एनालिटिक्स र वेबसाइट एनालिटिक्स कसरी प्रयोग हुन्छन् र तिनलाई कसरी बन्द गर्ने।",
      "sections": [
        [
          "",
          "अद्यावधिक: ३१ डिसेम्बर २०२६। यो नीति अनुप ढकाल र योगदानकर्ताहरूले बनाएको neptype.com र NepType एपहरूमा लागू हुन्छ।"
        ],
        [
          "तपाईंको लेखाइ",
          "NepType ले पाठ तपाईंको उपकरणमै रूपान्तरण गर्छ। लेखेको पाठ, तयार पाठ, हिज्जे सुझाव र क्लिपबोर्डका सामग्री एनालिटिक्समा पठाउँदैनौँ। टाइप गर्न खाता चाहिँदैन।"
        ],
        [
          "तपाईंले पठाएका रिपोर्ट",
          "NepType ले शब्द नमिलाए तपाईं चाहनुभयो भने रिपोर्ट पठाउन सक्नुहुन्छ। “पठाउनुहोस्” नथिचेसम्म केही पठाइँदैन। रिपोर्टमा फारममा देखिएको कुरा हुन्छ: तपाईंले लेखेको शब्द, NepType ले दिएको शब्द र तपाईंले थपेमा सही शब्द, वाक्य र टिप्पणी। प्लेटफर्म, लेखाइको मोड, थाहा भएमा एपको संस्करण र समय पनि राखिन्छ। नाम, खाता, IP ठेगाना वा उपकरणको परिचायक राख्दैनौँ। रिपोर्ट यो वेबसाइट चलाउने Netlify को निजी भण्डारमा र GitHub को निजी परियोजनामा रहन्छ, जुन अरूले देख्न सक्दैनन्। यसलाई NepType सुधार्न मात्र प्रयोग गर्छौँ। रिपोर्ट तपाईंसँग जोडिँदैन, त्यसैले नाम र निजी विवरण नलेख्नुहोस्।"
        ],
        [
          "iPhone र iPad किबोर्ड",
          "किबोर्ड एक्सटेन्सन अफलाइन चल्छ, यसमा एनालिटिक्सको कोड छैन र Full Access चाहिँदैन। अन्य एपमा NepType चलाउँदा पाठ उपकरणमै प्रशोधन हुन्छ। Full Access दिनुभएको छ भने किबोर्ड कुन दिन चलाइयो भन्ने मिति मात्र उपकरणमा टिपिन्छ। एपले ती मिति तल “एपको वैकल्पिक एनालिटिक्स” मा बताएअनुसार पठाउन सक्छ।"
        ],
        [
          "iPhone र iPad को मुख्य एप",
          "टाइपिङ प्याडले हालको मस्यौदा, लेखाइको मोड र रोजेको हिज्जे उपकरणमै राख्छ। Clear ले हालको मस्यौदा हटाउँछ। Copy र Share ले देखिएको पाठ क्लिपबोर्ड वा तपाईंले रोजेको ठाउँमा पठाउँछन्। राख्नुपर्ने पाठको छुट्टै प्रतिलिपि राख्नुहोस्।"
        ],
        [
          "फोनका एपमा My words",
          "My words मा तपाईंले थपेका शब्द तपाईंको फोनमै रहन्छन्। NepType ले ती शब्द कतै पठाउँदैन र ती फोनको ब्याकअपमा पनि राखिँदैनन्। नयाँ फोनमा यो सूची खाली हुन्छ।"
        ],
        [
          "फोनका एपमा Shortcuts",
          "तपाईंले राखेका सर्टकट, तिनका नाम र पाठ तपाईंको फोनमै रहन्छन्। NepType ले ती कतै पठाउँदैन र ती फोनको ब्याकअपमा पनि राखिँदैनन्। नयाँ फोनमा यो सूची खाली हुन्छ। पासवर्ड लेख्ने ठाउँमा किबोर्डले सर्टकट देखाउँदैन।"
        ],
        [
          "एपको वैकल्पिक एनालिटिक्स",
          "मुख्य एपले कुन सुविधा प्रयोग हुन्छन् र कार्यसम्पादनमा कहाँ समस्या छ भन्ने बुझ्न PostHog प्रयोग गर्छ। एनालिटिक्स सुरुमा सक्रिय हुन्छ। Help मा “Share anonymous usage analytics” बन्द गर्न सक्नुहुन्छ। यो सेटिङ जस्तो भए पनि किबोर्ड एक्सटेन्सन अफलाइन नै रहन्छ।"
        ],
        [
          "",
          "iPhone, iPad र Android मा NepType किबोर्ड कुन कुन दिन चलाइयो भन्ने पनि गनिन्छ। किबोर्डले मिति मात्र टिप्छ र एपले त्यो मिति अनियमित इन्स्टलेसन परिचायकसँग पठाउँछ। के लेखियो, कति लेखियो, कति बजे वा कुन एपमा लेखियो भन्ने टिपिँदैन। एनालिटिक्स बन्द गर्दा पठाउन बाँकी मिति मेटिन्छन्।"
        ],
        [
          "",
          "एपको एनालिटिक्समा अनियमित इन्स्टलेसन परिचायक, एप खोलेको र सुविधा प्रयोग गरेको घटना, रूपान्तरणमा लागेको समयको मोटामोटी मापन र iOS ले दिएका क्र्यास तथा कार्यसम्पादनका संख्यात्मक सारांश हुन्छन्। यसलाई एप सुधार्न प्रयोग गर्छौँ। नाम, इमेल, खाता वा विज्ञापन परिचायक जोड्दैनौँ। विज्ञापन वा अन्य कम्पनीका एप र वेबसाइटमा तपाईंलाई पछ्याउन यो डेटा प्रयोग गर्दैनौँ।"
        ],
        [
          "",
          "एपका घटनामा लेखेको वा तयार पाठ, सुझावका शब्द, क्लिपबोर्ड, पाठको लम्बाइ, वरिपरिको पाठ, लेखिरहेको एपको नाम र URL समावेश हुँदैनन्। सेसन रेकर्डिङ, स्वचालित इनपुट सङ्कलन र स्थानसम्बन्धी जानकारी थप्ने सुविधा बन्द छन्। एनालिटिक्स बन्द गर्दा नयाँ सङ्कलन रोकिन्छ, तर पठाउन थालिसकेको अनुरोध पूरा हुन सक्छ। फेरि सक्रिय गर्दा पहिले लाममा रहेका घटना पठाइन सक्छन्।"
        ],
        [
          "नयाँ संस्करण आएको छ कि भनेर हेर्ने",
          "फोनका एपले एप स्टोरमा NepType को नयाँ संस्करण आएको छ कि छैन भनेर हेर्छन्, ताकि तपाईंलाई जानकारी दिन सकियोस्। यो एप खोल्दा हुन्छ र एनालिटिक्सको सेटिङमा भर पर्दैन। iPhone र iPad को एपले Apple को सार्वजनिक सेवालाई सोध्छ र जवाफ पाएपछि एक दिनसम्म फेरि सोध्दैन। NepType ले एपको सार्वजनिक परिचायक मात्र पठाउँछ। लेखेको पाठ वा तपाईंलाई चिनाउने कुनै कुरा पठाउँदैन। अन्य वेब अनुरोधमा जस्तै Apple ले तपाईंको IP ठेगाना र एप तथा सिस्टमको संस्करण र भाषाजस्ता सामान्य जडान विवरण पाउँछ। Android मा यो काम Google Play ले गर्छ र NepType आफैँले संस्करणबारे कुनै अनुरोध पठाउँदैन। किबोर्डले एप स्टोरलाई कहिल्यै सम्पर्क गर्दैन। एपले उपकरणमा राखेको टिपोट मात्र पढ्छ।"
        ],
        [
          "Mac र Windows एप",
          "डेस्कटप टाइपिङ प्याडले खाता र टेलिमेट्रीबिना अफलाइन पाठ प्रशोधन गर्छ। हालको मस्यौदा, लेखाइको मोड र रोजेको हिज्जे स्थानीय रूपमा राख्छ। Clear ले मस्यौदाको पाठ हटाउँछ।"
        ],
        [
          "ब्राउजरको टाइपिङ प्याड",
          "टाइपिङ इन्जिन र शब्दकोश लोड गर्न वेबसाइटलाई इन्टरनेट चाहिन्छ। त्यसपछि टाइपिङ ब्राउजरमै हुन्छ। पृष्ठ बन्द गर्दा वा फेरि लोड गर्दा ब्राउजरको मस्यौदा रहँदैन। राख्नुपर्ने पाठ पहिले कपी गर्नुहोस्।"
        ],
        [
          "वेबसाइट एनालिटिक्स",
          "पहिले बन्द गर्नुभएको छैन र ब्राउजरले गोपनीयता संकेत पठाएको छैन भने वेबसाइट एनालिटिक्स अनुमति सोध्ने सन्देशबिना आफैँ सुरु हुन्छ। फुटरमा अथवा यही पृष्ठमा रहेको एनालिटिक्स सेटिङबाट बन्द गर्न सक्नुहुन्छ। तपाईंको रोजाइ यस ब्राउजरमा राखिन्छ। एनालिटिक्सबिना पनि टाइप र कपी गर्न मिल्छ। Do Not Track र Global Privacy Control संकेत पालना गर्छौँ। Google Analytics ले ब्राउजर र पृष्ठ भ्रमण गन्न कुकी प्रयोग गर्छ। यसले सामान्य सत्र र सहभागिताको मापन पनि रेकर्ड गर्न सक्छ। PostHog ले पृष्ठ भ्रमण र सुविधाको मोटामोटी प्रयोग गन्न हालको पृष्ठका लागि अनियमित परिचायक प्रयोग गर्छ। यसको परिचायक र मेटाडेटा अर्को पृष्ठ खोल्दासम्म राखिँदैन। प्रकाशित पृष्ठका पथ र जाँचिएका खोज सेवाका मूल डोमेन मात्र पठाउँछौँ। URL का query र fragment, अन्य स्रोत URL, लेखेको वा तयार पाठ, रोजेका शब्द, क्लिपबोर्ड, फाराममा भरेका विवरण र खोजीका शब्द पठाउँदैनौँ। स्वचालित enhanced measurement, विज्ञापन व्यक्तिगतकरण, Google Signals र सेसन रेकर्डिङ बन्द छन्। एनालिटिक्स बन्द गर्दा नयाँ मापन रोकिन्छ र यस साइटका Google Analytics कुकी हट्छन्। पठाउन थालिसकेको अनुरोध भने पूरा हुन सक्छ।"
        ],
        [
          "सेवा प्रदायक र भण्डारण",
          "यो वेबसाइट र फन्टहरू Netlify बाट उपलब्ध हुन्छन्। वेबसाइट एनालिटिक्स सक्रिय हुँदा Google र PostHog ले माथि वर्णन गरिएको वेबसाइट मापन तथा ब्राउजर, उपकरण र जडानसम्बन्धी जानकारी प्रशोधन गर्छन्। अनुरोध प्राप्त गर्ने सेवाले IP ठेगाना पाउँछ। रिपोर्टमा देशको अनुमानित जानकारी हुन सक्छ। प्रदायकले आफ्ना गोपनीयता सर्तअनुसार तपाईंको देशबाहिर डेटा प्रशोधन गर्न सक्छन्। हामी user ID राख्दैनौँ र वेबसाइट एनालिटिक्स विज्ञापनका लागि प्रयोग गर्दैनौँ।",
          {
            "links": [
              [
                "Google को गोपनीयता नीति",
                "https://policies.google.com/privacy"
              ],
              [
                "PostHog को गोपनीयता नीति",
                "https://posthog.com/privacy"
              ],
              [
                "Netlify को गोपनीयता विवरण",
                "https://www.netlify.com/privacy/"
              ]
            ]
          }
        ],
        [
          "तपाईंका विकल्प र प्रश्न",
          "खाताबिना NepType चलाउन, वैकल्पिक एनालिटिक्स बन्द गर्न र उपकरणमा राखिएको मस्यौदा खाली गर्न सक्नुहुन्छ। प्रदायकले पाइसकेको एनालिटिक्स उपकरणमा रहेको डेटाभन्दा छुट्टै हुन्छ। गोपनीयता वा एनालिटिक्स डेटासम्बन्धी अनुरोधका लागि GitHub मा परियोजनालाई सम्पर्क गर्नुहोस्। सार्वजनिक issue मा निजी पाठ नराख्नुहोस्।",
          {
            "links": [
              [
                "NepType लाई सम्पर्क गर्नुहोस्",
                "https://github.com/anuphunt/nep-type/issues"
              ]
            ]
          }
        ],
        [
          "नीतिमा परिवर्तन",
          "डेटा प्रयोग गर्ने तरिका फेरिँदा यो पृष्ठ र मिति अद्यावधिक गर्नेछौँ।",
          {
            "links": [
              [
                "सेवाका सर्तहरू",
                "/terms/"
              ]
            ]
          }
        ]
      ]
    }
  },
  "terms": {
    "en": {
      "title": "Terms of Service | NepType",
      "heading": "Terms of Service",
      "description": "Terms for using the NepType website and typing apps, including text accuracy, open-source licenses, privacy and support.",
      "sections": [
        [
          "",
          "Updated November 3, 2026. These terms cover the NepType website and typing apps provided by Anup Dhakal and contributors. By using the service, you agree to these terms. If you do not agree, stop using it."
        ],
        [
          "Using NepType",
          "NepType turns Romanized Nepali into Nepali Unicode and helps you choose spellings. Language detection and spelling suggestions can be wrong, especially for names and words shared by Nepali and English. Check the output before sending or relying on it. You are responsible for the text you enter and share."
        ],
        [
          "Your content",
          "Your text belongs to you. These terms do not transfer ownership of what you type to NepType. Keep a separate copy of important work; local drafts and browser sessions are not a backup service."
        ],
        [
          "Acceptable use",
          "Use NepType lawfully and respect other people’s rights. Do not interfere with the website, attempt unauthorized access or distribute harmful software through the project’s services."
        ],
        [
          "Software licenses",
          "The project’s original code is available under the MIT license. Third-party components and dictionary data have their own notices and terms. Those licenses govern your rights to use, copy, modify and distribute the relevant software or data. These service terms do not reduce rights granted by those licenses.",
          {
            "links": [
              [
                "Source and license",
                "https://github.com/anuphunt/nep-type"
              ],
              [
                "Third-party notices",
                "https://github.com/anuphunt/nep-type/blob/main/THIRD_PARTY_NOTICES.md"
              ]
            ]
          }
        ],
        [
          "App Store downloads",
          "Apps downloaded from Apple’s App Store are also subject to Apple’s applicable terms and the Apple Standard End User License Agreement unless a separate license is provided with the app.",
          {
            "links": [
              [
                "Apple Standard End User License Agreement",
                "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"
              ]
            ]
          }
        ],
        [
          "Privacy",
          "Our Privacy Policy explains local text processing, saved drafts, optional app analytics and website analytics.",
          {
            "links": [
              [
                "Read the Privacy Policy",
                "/privacy/"
              ]
            ]
          }
        ],
        [
          "Availability and responsibility",
          "We may update the service, change features or discontinue it. We do not promise uninterrupted availability, error-free output or compatibility with every app or device. To the extent permitted by applicable law, the service is provided as available without warranties, and we are not responsible for losses caused by reliance on incorrect output, loss of drafts or interruptions. Nothing in these terms excludes rights or liability that the law does not allow us to exclude."
        ],
        [
          "Other services",
          "Links, downloads and sharing destinations may be operated by other providers. Their terms and privacy policies apply to your use of those services."
        ],
        [
          "Changes and contact",
          "We will post changes to these terms here with an updated date. For questions or support, contact the project through GitHub. Avoid posting private text or account details in a public issue.",
          {
            "links": [
              [
                "Contact NepType",
                "https://github.com/anuphunt/nep-type/issues"
              ]
            ]
          }
        ]
      ]
    },
    "ne": {
      "title": "सेवाका सर्तहरू | NepType",
      "heading": "सेवाका सर्तहरू",
      "description": "NepType वेबसाइट र टाइपिङ एप प्रयोग गर्ने सर्तहरू: पाठको शुद्धता, खुला स्रोत लाइसेन्स, गोपनीयता र सहयोग।",
      "sections": [
        [
          "",
          "अद्यावधिक: ३ नोभेम्बर २०२६। यी सर्त अनुप ढकाल र योगदानकर्ताहरूले उपलब्ध गराएको NepType वेबसाइट र टाइपिङ एपहरूमा लागू हुन्छन्। सेवा प्रयोग गर्दा तपाईं यी सर्तमा सहमत हुनुहुन्छ। सहमत नभए प्रयोग नगर्नुहोस्।"
        ],
        [
          "NepType को प्रयोग",
          "NepType ले रोमनमा लेखेको नेपालीलाई नेपाली युनिकोडमा बदल्छ र हिज्जे रोज्न मद्दत गर्छ। भाषा पहिचान र हिज्जे सुझाव गलत हुन सक्छन्, विशेष गरी नाम र नेपाली तथा अंग्रेजी दुवैमा आउने शब्दमा। पाठ पठाउनुअघि वा त्यसमा भर पर्नुअघि जाँच्नुहोस्। तपाईंले लेख्ने र सेयर गर्ने पाठको जिम्मेवारी तपाईंकै हुन्छ।"
        ],
        [
          "तपाईंको सामग्री",
          "तपाईंको पाठ तपाईंकै हो। यी सर्तले तपाईंले लेखेको पाठको स्वामित्व NepType लाई दिँदैनन्। महत्त्वपूर्ण कामको छुट्टै प्रतिलिपि राख्नुहोस्। स्थानीय मस्यौदा र ब्राउजर सेसन ब्याकअप सेवा होइनन्।"
        ],
        [
          "स्वीकार्य प्रयोग",
          "कानुनअनुसार NepType प्रयोग गर्नुहोस् र अरूका अधिकारको सम्मान गर्नुहोस्। वेबसाइटमा बाधा पुर्‍याउने, अनधिकृत पहुँच खोज्ने वा परियोजनाका सेवाबाट हानिकारक सफ्टवेयर फैलाउने काम नगर्नुहोस्।"
        ],
        [
          "सफ्टवेयर लाइसेन्स",
          "परियोजनाको मूल कोड MIT लाइसेन्समा उपलब्ध छ। बाह्य कम्पोनेन्ट र शब्दकोश डेटाका आफ्नै सूचना र सर्त छन्। सम्बन्धित सफ्टवेयर वा डेटा प्रयोग, प्रतिलिपि, परिवर्तन र वितरण गर्ने अधिकार ती लाइसेन्सले निर्धारण गर्छन्। यी सेवाका सर्तले ती लाइसेन्सबाट पाएका अधिकार घटाउँदैनन्।",
          {
            "links": [
              [
                "स्रोत र लाइसेन्स",
                "https://github.com/anuphunt/nep-type"
              ],
              [
                "बाह्य सामग्रीका सूचना",
                "https://github.com/anuphunt/nep-type/blob/main/THIRD_PARTY_NOTICES.md"
              ]
            ]
          }
        ],
        [
          "App Store बाट डाउनलोड",
          "Apple को App Store बाट डाउनलोड गरेका एपमा Apple का सम्बन्धित सर्त र Apple Standard End User License Agreement पनि लागू हुन्छन्, जबसम्म एपसँग छुट्टै लाइसेन्स दिइएको हुँदैन।",
          {
            "links": [
              [
                "Apple Standard End User License Agreement",
                "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"
              ]
            ]
          }
        ],
        [
          "गोपनीयता",
          "गोपनीयता नीतिमा उपकरणमै हुने पाठ प्रशोधन, सुरक्षित मस्यौदा, एपको वैकल्पिक एनालिटिक्स र वेबसाइट एनालिटिक्सबारे वर्णन गरिएको छ।",
          {
            "links": [
              [
                "गोपनीयता नीति पढ्नुहोस्",
                "/privacy/"
              ]
            ]
          }
        ],
        [
          "उपलब्धता र जिम्मेवारी",
          "हामी सेवा अद्यावधिक गर्न, सुविधा बदल्न वा सेवा बन्द गर्न सक्छौँ। सधैँ उपलब्ध हुने, पाठ सधैँ सही हुने वा हरेक एप र उपकरणमा चल्ने वाचा गर्दैनौँ। लागू कानुनले अनुमति दिएसम्म सेवा उपलब्ध अवस्थामै बिनावारेन्टी दिइन्छ। गलत पाठमा भर पर्दा, मस्यौदा हराउँदा वा सेवा रोकिँदा भएको क्षतिको जिम्मेवारी लिँदैनौँ। कानुनले हटाउन नदिने अधिकार वा जिम्मेवारी यी सर्तले हटाउँदैनन्।"
        ],
        [
          "अन्य सेवा",
          "लिङ्क, डाउनलोड र सेयर गर्ने गन्तव्य अन्य प्रदायकले सञ्चालन गरेका हुन सक्छन्। ती सेवा प्रयोग गर्दा तिनकै सर्त र गोपनीयता नीति लागू हुन्छन्।"
        ],
        [
          "परिवर्तन र सम्पर्क",
          "यी सर्तमा परिवर्तन भए अद्यावधिक मितिसहित यहीँ राख्नेछौँ। प्रश्न वा सहयोगका लागि GitHub मा परियोजनालाई सम्पर्क गर्नुहोस्। सार्वजनिक issue मा निजी पाठ वा खाताका विवरण नराख्नुहोस्।",
          {
            "links": [
              [
                "NepType लाई सम्पर्क गर्नुहोस्",
                "https://github.com/anuphunt/nep-type/issues"
              ]
            ]
          }
        ]
      ]
    }
  }
};

for (const [locale, page] of Object.entries(legalPages.privacy)) page.sections = withWordUpdates(locale, privacySections(locale, page.sections));
