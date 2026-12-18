/**
 * Daily duas (mostly from Hisn al-Muslim). Arabic, transliteration, meaning and source.
 * Have a teacher check this list before adding to it.
 */
export interface Dua {
  title: string;
  category: string;
  arabic: string;
  translit: string;
  meaning: string;
  source: string;
  times?: string;
}

export const DUA_CATEGORIES = ['Morning & evening', 'After salah', 'Mosque', 'Home', 'Food', 'Travel', 'Sleep', 'Knowledge', 'From the Qur\'an'] as const;

export const DUAS: readonly Dua[] = [
  {
    title: 'In the morning', category: 'Morning & evening',
    arabic: 'اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ',
    translit: 'Allāhumma bika aṣbaḥnā, wa bika amsaynā, wa bika naḥyā, wa bika namūtu, wa ilaykan-nushūr',
    meaning: 'O Allah, by You we enter the morning and by You we enter the evening, by You we live and by You we die, and to You is the resurrection.',
    source: 'Tirmidhi',
  },
  {
    title: 'In the evening', category: 'Morning & evening',
    arabic: 'اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ',
    translit: 'Allāhumma bika amsaynā, wa bika aṣbaḥnā, wa bika naḥyā, wa bika namūtu, wa ilaykal-maṣīr',
    meaning: 'O Allah, by You we enter the evening and by You we enter the morning, by You we live and by You we die, and to You is the return.',
    source: 'Tirmidhi',
  },
  {
    title: 'For protection', category: 'Morning & evening', times: '3 times',
    arabic: 'بِسْمِ اللَّهِ الَّذِي لَا يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلَا فِي السَّمَاءِ، وَهُوَ السَّمِيعُ الْعَلِيمُ',
    translit: 'Bismillāhil-ladhī lā yaḍurru ma‘asmihī shay’un fil-arḍi wa lā fis-samā’, wa huwas-samī‘ul-‘alīm',
    meaning: 'In the name of Allah, with whose name nothing on earth or in the heavens can cause harm, and He is the All-Hearing, the All-Knowing.',
    source: 'Abu Dawud, Tirmidhi',
  },
  {
    title: 'Trusting Allah', category: 'Morning & evening', times: '7 times',
    arabic: 'حَسْبِيَ اللَّهُ لَا إِلَهَ إِلَّا هُوَ، عَلَيْهِ تَوَكَّلْتُ، وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ',
    translit: 'Ḥasbiyallāhu lā ilāha illā huwa, ‘alayhi tawakkaltu, wa huwa rabbul-‘arshil-‘aẓīm',
    meaning: 'Allah is enough for me; there is no god but Him. In Him I put my trust, and He is the Lord of the Mighty Throne.',
    source: 'Abu Dawud (At-Tawbah 9:129)',
  },
  {
    title: 'Right after the salam', category: 'After salah',
    arabic: 'أَسْتَغْفِرُ اللَّهَ (ثَلَاثًا)، اللَّهُمَّ أَنْتَ السَّلَامُ وَمِنْكَ السَّلَامُ، تَبَارَكْتَ يَا ذَا الْجَلَالِ وَالْإِكْرَامِ',
    translit: 'Astaghfirullāh (3 times). Allāhumma antas-salāmu wa minkas-salām, tabārakta yā dhal-jalāli wal-ikrām',
    meaning: 'I ask Allah for forgiveness (3 times). O Allah, You are Peace and from You comes peace. Blessed are You, Owner of majesty and honour.',
    source: 'Muslim',
  },
  {
    title: 'Tasbih after salah', category: 'After salah',
    arabic: 'سُبْحَانَ اللَّهِ (٣٣)، الْحَمْدُ لِلَّهِ (٣٣)، اللَّهُ أَكْبَرُ (٣٣)، لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ',
    translit: 'Subḥānallāh (33), Alḥamdulillāh (33), Allāhu akbar (33), lā ilāha illallāhu waḥdahū lā sharīka lah, lahul-mulku wa lahul-ḥamd, wa huwa ‘alā kulli shay’in qadīr',
    meaning: 'Glory be to Allah, all praise is for Allah, Allah is the Greatest (33 times each), then: there is no god but Allah alone, without partner; His is the dominion and His is the praise, and He has power over all things.',
    source: 'Muslim',
  },
  {
    title: 'Help me remember You', category: 'After salah',
    arabic: 'اللَّهُمَّ أَعِنِّي عَلَى ذِكْرِكَ وَشُكْرِكَ وَحُسْنِ عِبَادَتِكَ',
    translit: 'Allāhumma a‘innī ‘alā dhikrika wa shukrika wa ḥusni ‘ibādatik',
    meaning: 'O Allah, help me to remember You, to thank You, and to worship You well.',
    source: 'Abu Dawud, Nasa’i',
  },
  {
    title: 'Entering the mosque', category: 'Mosque',
    arabic: 'اللَّهُمَّ افْتَحْ لِي أَبْوَابَ رَحْمَتِكَ',
    translit: 'Allāhummaftaḥ lī abwāba raḥmatik',
    meaning: 'O Allah, open for me the doors of Your mercy.',
    source: 'Muslim',
  },
  {
    title: 'Leaving the mosque', category: 'Mosque',
    arabic: 'اللَّهُمَّ إِنِّي أَسْأَلُكَ مِنْ فَضْلِكَ',
    translit: 'Allāhumma innī as’aluka min faḍlik',
    meaning: 'O Allah, I ask You of Your bounty.',
    source: 'Muslim',
  },
  {
    title: 'Leaving the house', category: 'Home',
    arabic: 'بِسْمِ اللَّهِ، تَوَكَّلْتُ عَلَى اللَّهِ، وَلَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ',
    translit: 'Bismillāh, tawakkaltu ‘alallāh, wa lā ḥawla wa lā quwwata illā billāh',
    meaning: 'In the name of Allah, I put my trust in Allah, and there is no power and no strength except with Allah.',
    source: 'Abu Dawud, Tirmidhi',
  },
  {
    title: 'Entering the toilet', category: 'Home',
    arabic: 'اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْخُبُثِ وَالْخَبَائِثِ',
    translit: 'Allāhumma innī a‘ūdhu bika minal-khubuthi wal-khabā’ith',
    meaning: 'O Allah, I seek refuge in You from evil and from evil beings.',
    source: 'Bukhari, Muslim',
  },
  {
    title: 'Leaving the toilet', category: 'Home',
    arabic: 'غُفْرَانَكَ',
    translit: 'Ghufrānak',
    meaning: 'I ask You for forgiveness.',
    source: 'Abu Dawud, Tirmidhi',
  },
  {
    title: 'Before eating', category: 'Food',
    arabic: 'بِسْمِ اللَّهِ',
    translit: 'Bismillāh',
    meaning: 'In the name of Allah.',
    source: 'Abu Dawud, Tirmidhi',
  },
  {
    title: 'If you forgot at the start', category: 'Food',
    arabic: 'بِسْمِ اللَّهِ فِي أَوَّلِهِ وَآخِرِهِ',
    translit: 'Bismillāhi fī awwalihī wa ākhirih',
    meaning: 'In the name of Allah, at its beginning and at its end.',
    source: 'Abu Dawud, Tirmidhi',
  },
  {
    title: 'After eating', category: 'Food',
    arabic: 'الْحَمْدُ لِلَّهِ الَّذِي أَطْعَمَنِي هَذَا، وَرَزَقَنِيهِ مِنْ غَيْرِ حَوْلٍ مِنِّي وَلَا قُوَّةٍ',
    translit: 'Alḥamdu lillāhil-ladhī aṭ‘amanī hādhā, wa razaqanīhi min ghayri ḥawlin minnī wa lā quwwah',
    meaning: 'All praise is for Allah who fed me this and provided it for me without any power or strength from me.',
    source: 'Abu Dawud, Tirmidhi, Ibn Majah',
  },
  {
    title: 'Riding or setting off', category: 'Travel',
    arabic: 'سُبْحَانَ الَّذِي سَخَّرَ لَنَا هَذَا وَمَا كُنَّا لَهُ مُقْرِنِينَ، وَإِنَّا إِلَى رَبِّنَا لَمُنْقَلِبُونَ',
    translit: 'Subḥānal-ladhī sakhkhara lanā hādhā wa mā kunnā lahū muqrinīn, wa innā ilā rabbinā lamunqalibūn',
    meaning: 'Glory be to the One who has placed this at our service, for we could not have done it ourselves, and to our Lord we will surely return.',
    source: 'Az-Zukhruf 43:13–14; Muslim',
  },
  {
    title: 'Before sleeping', category: 'Sleep',
    arabic: 'بِاسْمِكَ اللَّهُمَّ أَمُوتُ وَأَحْيَا',
    translit: 'Bismika Allāhumma amūtu wa aḥyā',
    meaning: 'In Your name, O Allah, I die and I live.',
    source: 'Bukhari',
  },
  {
    title: 'On waking up', category: 'Sleep',
    arabic: 'الْحَمْدُ لِلَّهِ الَّذِي أَحْيَانَا بَعْدَ مَا أَمَاتَنَا، وَإِلَيْهِ النُّشُورُ',
    translit: 'Alḥamdu lillāhil-ladhī aḥyānā ba‘da mā amātanā, wa ilayhin-nushūr',
    meaning: 'All praise is for Allah who gave us life after He caused us to die, and to Him is the resurrection.',
    source: 'Bukhari',
  },
  {
    title: 'Before studying', category: 'Knowledge',
    arabic: 'اللَّهُمَّ انْفَعْنِي بِمَا عَلَّمْتَنِي، وَعَلِّمْنِي مَا يَنْفَعُنِي، وَزِدْنِي عِلْمًا',
    translit: 'Allāhummanfa‘nī bimā ‘allamtanī, wa ‘allimnī mā yanfa‘unī, wa zidnī ‘ilmā',
    meaning: 'O Allah, benefit me with what You have taught me, teach me what will benefit me, and increase me in knowledge.',
    source: 'Tirmidhi, Ibn Majah',
  },
  {
    title: 'For more knowledge', category: 'Knowledge',
    arabic: 'رَبِّ زِدْنِي عِلْمًا',
    translit: 'Rabbi zidnī ‘ilmā',
    meaning: 'My Lord, increase me in knowledge.',
    source: 'Ta-Ha 20:114',
  },
  {
    title: 'Good in both worlds', category: 'From the Qur\'an',
    arabic: 'رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ',
    translit: 'Rabbanā ātinā fid-dunyā ḥasanatan wa fil-ākhirati ḥasanatan wa qinā ‘adhāban-nār',
    meaning: 'Our Lord, give us good in this world and good in the Hereafter, and protect us from the punishment of the Fire.',
    source: 'Al-Baqarah 2:201',
  },
  {
    title: 'For parents', category: 'From the Qur\'an',
    arabic: 'رَبِّ ارْحَمْهُمَا كَمَا رَبَّيَانِي صَغِيرًا',
    translit: 'Rabbir-ḥamhumā kamā rabbayānī ṣaghīrā',
    meaning: 'My Lord, have mercy on them both as they raised me when I was small.',
    source: 'Al-Isra 17:24',
  },
];
