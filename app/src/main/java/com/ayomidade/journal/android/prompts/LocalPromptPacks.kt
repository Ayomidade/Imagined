package com.ayomidade.journal.android.prompts

import com.ayomidade.journal.android.i18n.AppLanguage
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.i18n.TextNormalizer

/**
 * Separate, culturally grounded writing prompt packs for Nigerian languages.
 * Each pack is written directly for everyday Nigerian life (family, friends, work and hustle,
 * school, transport and traffic, light and fuel stress, food, small joys, community, goals,
 * and rest) rather than literally translated from English. Neutral on religion and politics.
 * All text is stored in composed Unicode (NFC).
 */
object LocalPromptPacks {

    val PCM_PROMPTS: List<WritingPrompt> = listOf(
        // Family & friends
        WritingPrompt("pcm_1", PromptTheme.CONNECTION, "Who from your family check on you recently wey make your mind soft?"),
        WritingPrompt("pcm_2", PromptTheme.CONNECTION, "Which gist with your paddy still dey make you smile today?"),
        WritingPrompt("pcm_3", PromptTheme.CONNECTION, "Who you don plan say you wan call or visit dis week?"),
        WritingPrompt("pcm_4", PromptTheme.CONNECTION, "Wetin your mama, papa, or elder tell you once wey still dey help you?"),
        WritingPrompt("pcm_5", PromptTheme.CONNECTION, "How you show love for somebody near you dis week, even if na small tin?"),
        WritingPrompt("pcm_6", PromptTheme.CONNECTION, "Which friend always calm you down when matter plenty?"),
        // Work & hustle
        WritingPrompt("pcm_7", PromptTheme.GROWTH, "How your hustle move today, even if na just one small step?"),
        WritingPrompt("pcm_8", PromptTheme.CLARITY, "Wetin dey chop your energy pass for work or business dis week?"),
        WritingPrompt("pcm_9", PromptTheme.GRATITUDE, "Which client, coworker, or customer treat you well today?"),
        WritingPrompt("pcm_10", PromptTheme.GROWTH, "Wetin you learn from one mistake wey happen for work lately?"),
        WritingPrompt("pcm_11", PromptTheme.CLARITY, "If you fit finish just one serious task tomorrow, which one go be am?"),
        WritingPrompt("pcm_12", PromptTheme.REFLECTION, "How you take balance chasing money and keeping your peace today?"),
        // School & learning
        WritingPrompt("pcm_13", PromptTheme.GROWTH, "Which topic, skill, or course sweet you to read or practice recently?"),
        WritingPrompt("pcm_14", PromptTheme.REFLECTION, "Wetin for class or study stress you today, and how you handle am?"),
        WritingPrompt("pcm_15", PromptTheme.GRATITUDE, "Who explain something difficult wey finally enter your head?"),
        WritingPrompt("pcm_16", PromptTheme.GROWTH, "Which small habit fit make your reading or learning easier dis month?"),
        // Transport & traffic
        WritingPrompt("pcm_17", PromptTheme.EVERYDAY_LIFE, "How waka take be today? Any go-slow or keke story wey stay for your head?"),
        WritingPrompt("pcm_18", PromptTheme.EVERYDAY_LIFE, "Wetin you notice from bus, bike, or car window today wey people no dey look?"),
        WritingPrompt("pcm_19", PromptTheme.REFLECTION, "When traffic hold you today, wetin you think about or listen to?"),
        WritingPrompt("pcm_20", PromptTheme.GRATITUDE, "Which day dis week road free small and your waka smooth?"),
        // Light, water & fuel stress
        WritingPrompt("pcm_21", PromptTheme.EVERYDAY_LIFE, "How light and fuel behave today? How e affect your plan?"),
        WritingPrompt("pcm_22", PromptTheme.EVERYDAY_LIFE, "When light off or gen no start, wetin help you keep your cool?"),
        WritingPrompt("pcm_23", PromptTheme.REST, "If house get steady light and breeze tonight, wetin you go just enjoy?"),
        WritingPrompt("pcm_24", PromptTheme.REFLECTION, "Which everyday bill or stress dey heavy for your chest dis week?"),
        // Food
        WritingPrompt("pcm_25", PromptTheme.GRATITUDE, "Wetin you chop today wey really enter body?"),
        WritingPrompt("pcm_26", PromptTheme.EVERYDAY_LIFE, "Which home food you dey crave right now, and who sabi cook am pass?"),
        WritingPrompt("pcm_27", PromptTheme.CREATIVITY, "If you get full Saturday to cook anything you like, wetin go dey pot?"),
        WritingPrompt("pcm_28", PromptTheme.CONNECTION, "Remember one time food bring plenty laugh around table with your people."),
        // Small joys
        WritingPrompt("pcm_29", PromptTheme.GRATITUDE, "Which tiny sweet tin happen today wey make you smile small?"),
        WritingPrompt("pcm_30", PromptTheme.EVERYDAY_LIFE, "Which song, breeze, or evening sky calm your mind dis week?"),
        WritingPrompt("pcm_31", PromptTheme.GRATITUDE, "Wetin go well today wey for easily spoil your mood?"),
        WritingPrompt("pcm_32", PromptTheme.CREATIVITY, "Write about one corner for your area where you dey feel peaceful."),
        // Community
        WritingPrompt("pcm_33", PromptTheme.CONNECTION, "How your street or estate be today? Any neighbor matter or nice gesture?"),
        WritingPrompt("pcm_34", PromptTheme.EVERYDAY_LIFE, "Wetin happen for market or junction today wey make you shake head or laugh?"),
        WritingPrompt("pcm_35", PromptTheme.CONNECTION, "How you contribute small kindness to your community dis month?"),
        // Goals & rest
        WritingPrompt("pcm_36", PromptTheme.CLARITY, "Which promise to yourself you wan carry softly into next week?"),
        WritingPrompt("pcm_37", PromptTheme.GROWTH, "Look back six months ago. Which wahala you don already pass?"),
        WritingPrompt("pcm_38", PromptTheme.REST, "Wetin your body dey beg for tonight: sleep, water, quiet, or good gist?"),
        WritingPrompt("pcm_39", PromptTheme.REST, "Which unfinished matter fit wait till tomorrow without any wahala?"),
        WritingPrompt("pcm_40", PromptTheme.REST, "When last you siddon without rushing anything at all?"),
        WritingPrompt("pcm_41", PromptTheme.CLARITY, "Wetin you dey hold tight wey you fit drop small tonight?"),
        WritingPrompt("pcm_42", PromptTheme.REFLECTION, "If today get one short title, wetin you go call am?"),
    ).map { it.copy(text = TextNormalizer.toNfc(it.text)) }

    val YO_PROMPTS: List<WritingPrompt> = listOf(
        // Family & friends
        WritingPrompt("yo_1", PromptTheme.CONNECTION, "Ta ni nínú ẹbí rẹ tó rán ọ létí ohun tó dára lẹ́nu àìpẹ́ yìí?"),
        WritingPrompt("yo_2", PromptTheme.CONNECTION, "Ìbánisọ̀rọ̀ wo pẹ̀lú ọ̀rẹ́ rẹ ló ṣì ń mú inú rẹ dùn òní?"),
        WritingPrompt("yo_3", PromptTheme.CONNECTION, "Ta ló wà lọ́kàn rẹ tí o fẹ́ pè lórí fóònù tàbí bẹ̀ wò ní ọ̀sẹ̀ yìí?"),
        WritingPrompt("yo_4", PromptTheme.CONNECTION, "Ìmọ̀ràn wo láti ọ̀dọ̀ àgbàlagbà ilé ló ṣì ń ràn ọ́ lọ́wọ́?"),
        WritingPrompt("yo_5", PromptTheme.CONNECTION, "Báwo lo ṣe fi ìtọ́jú hàn sí ẹnì kan lẹ́gbẹ̀ẹ́ rẹ ní ọ̀sẹ̀ yìí?"),
        WritingPrompt("yo_6", PromptTheme.CONNECTION, "Ọ̀rẹ́ wo ló máa ń jẹ́ kí ọkàn rẹ balẹ̀ nígbà tí ọ̀rọ̀ bá pọ̀?"),
        // Work & hustle
        WritingPrompt("yo_7", PromptTheme.GROWTH, "Báwo ni iṣẹ́ tàbí òwò rẹ ṣe rí òní, kódà kí ó jẹ́ ìgbésẹ̀ kékeré?"),
        WritingPrompt("yo_8", PromptTheme.CLARITY, "Ohun wo níbi iṣẹ́ ló ń gba agbára rẹ jù ní ọ̀sẹ̀ yìí?"),
        WritingPrompt("yo_9", PromptTheme.GRATITUDE, "Ta ni alábàáṣiṣẹ́ tàbí oníbàárà tó ṣe dáadáa sí ọ òní?"),
        WritingPrompt("yo_10", PromptTheme.GROWTH, "Ẹ̀kọ́ wo lo kọ́ láti inú àṣìṣe kékeré kan tó ṣẹlẹ̀ lẹ́nu iṣẹ́?"),
        WritingPrompt("yo_11", PromptTheme.CLARITY, "Tí o bá lè parí iṣẹ́ kan ṣoṣo lọ́la, èwo ló ṣe pàtàkì jù?"),
        WritingPrompt("yo_12", PromptTheme.REFLECTION, "Báwo lo ṣe ṣe ìwọ̀ntúnwọ̀nsì láàárín wíwá owó àti níní àlàáfíà ọkàn?"),
        // School & learning
        WritingPrompt("yo_13", PromptTheme.GROWTH, "Ohun wo lo kà tàbí kọ́ lẹ́nu àìpẹ́ yìí tó dùn mọ́ ọ?"),
        WritingPrompt("yo_14", PromptTheme.REFLECTION, "Kí ló rẹ̀ ọ́ nínú ìkẹ́kọ̀ọ́ òní, báwo lo sì ṣe borí rẹ̀?"),
        WritingPrompt("yo_15", PromptTheme.GRATITUDE, "Ta ló ṣàlàyé ohun tó le díẹ̀ fún ọ tó sì yé ọ́ nígbẹ̀yìn?"),
        WritingPrompt("yo_16", PromptTheme.GROWTH, "Ìwà kékeré wo ló lè mú kí ìkẹ́kọ̀ọ́ rẹ rọrùn ní oṣù yìí?"),
        // Transport & traffic
        WritingPrompt("yo_17", PromptTheme.EVERYDAY_LIFE, "Báwo ni ìrìn-àjò òní ṣe rí? Ṣé o bá ìṣẹ̀lẹ̀ tàbí súnkẹrẹ-gbàkẹrẹ pàdé?"),
        WritingPrompt("yo_18", PromptTheme.EVERYDAY_LIFE, "Kí lo rí lójú ọ̀nà òní tí ọ̀pọ̀ èèyàn kì í kíyè sí?"),
        WritingPrompt("yo_19", PromptTheme.REFLECTION, "Nígbà tí ọkọ̀ dúró ní ojú ọ̀nà, kí lo rò lọ́kàn rẹ?"),
        WritingPrompt("yo_20", PromptTheme.GRATITUDE, "Ọjọ́ wo ní ọ̀sẹ̀ yìí ni ojú ọ̀nà ṣí dáadáa tí ìrìn rẹ rọrùn?"),
        // Light & fuel stress
        WritingPrompt("yo_21", PromptTheme.EVERYDAY_LIFE, "Báwo ni iná àti epo ṣe rí òní, báwo ló sì ṣe nípa lórí ètò rẹ?"),
        WritingPrompt("yo_22", PromptTheme.EVERYDAY_LIFE, "Nígbà tí iná bá lọ, kí ló ràn ọ́ lọ́wọ́ láti pa ọkàn rẹ mọ́?"),
        WritingPrompt("yo_23", PromptTheme.REST, "Tí iná bá dúró dáadáa pẹ̀lú afẹ́fẹ́ rere lálẹ́ yìí, kí lo máa gbádùn?"),
        WritingPrompt("yo_24", PromptTheme.REFLECTION, "Ìnáwó tàbí ìṣòro ojoojúmọ́ wo ló wọ ọ́ lọ́kàn ní ọ̀sẹ̀ yìí?"),
        // Food
        WritingPrompt("yo_25", PromptTheme.GRATITUDE, "Oúnjẹ wo lo jẹ òní tó dùn gan-an?"),
        WritingPrompt("yo_26", PromptTheme.EVERYDAY_LIFE, "Oúnjẹ ilé wo lo fẹ́ jẹ báyìí, ta ló sì mọ̀ ọ́n sè jù?"),
        WritingPrompt("yo_27", PromptTheme.CREATIVITY, "Tí o bá ní ọjọ́ Àbámẹ́ta kan láti sè ohun tó bá wù ọ́, kí lo máa sè?"),
        WritingPrompt("yo_28", PromptTheme.CONNECTION, "Rántí ìgbà kan tí oúnjẹ kó ẹ̀rín púpọ̀ wá sáàárín ìwọ àti àwọn èèyàn rẹ."),
        // Small joys
        WritingPrompt("yo_29", PromptTheme.GRATITUDE, "Ohun kékeré wo ló ṣẹlẹ̀ òní tó mú kí o rẹ́rìn-ín músẹ́?"),
        WritingPrompt("yo_30", PromptTheme.EVERYDAY_LIFE, "Orin, afẹ́fẹ́, tàbí àwọ̀ ìrọ̀lẹ́ wo ló tù ọ́ lára ní ọ̀sẹ̀ yìí?"),
        WritingPrompt("yo_31", PromptTheme.GRATITUDE, "Kí ló lọ dáadáa òní tó ìbá ti fa wahala?"),
        WritingPrompt("yo_32", PromptTheme.CREATIVITY, "Ṣe àpèjúwe ibi kan ní àdúgbò rẹ tí ó máa ń fún ọ ní ìdákẹ́jẹ́ẹ́."),
        // Community
        WritingPrompt("yo_33", PromptTheme.CONNECTION, "Báwo ni àdúgbò rẹ ṣe rí òní? Ṣé aládùúgbò kan ṣe ohun rere?"),
        WritingPrompt("yo_34", PromptTheme.EVERYDAY_LIFE, "Kí ló ṣẹlẹ̀ ní ọjà tàbí ojú òpópónà òní tó mú ọ rẹ́rìn-ín?"),
        WritingPrompt("yo_35", PromptTheme.CONNECTION, "Báwo lo ṣe fi oore kékeré kan ràn àdúgbò rẹ lọ́wọ́?"),
        // Goals & rest
        WritingPrompt("yo_36", PromptTheme.CLARITY, "Ìlérí kékeré wo fún ara rẹ lo fẹ́ mú lọ sí ọ̀sẹ̀ tó ń bọ̀?"),
        WritingPrompt("yo_37", PromptTheme.GROWTH, "Wo oṣù mẹ́fà sẹ́yìn. Ìṣòro wo lo ti borí báyìí?"),
        WritingPrompt("yo_38", PromptTheme.REST, "Kí ni ara rẹ ń béèrè fún lálẹ́ yìí: oorun, omi, tàbí ìdákẹ́jẹ́ẹ́?"),
        WritingPrompt("yo_39", PromptTheme.REST, "Iṣẹ́ wo tí kò tíì parí ló lè dúró dé ọ̀la láìsí ìṣòro?"),
        WritingPrompt("yo_40", PromptTheme.REST, "Ìgbà wo lo gbẹ̀yìn tí o jókòó láìsí ìkánjú rárá?"),
    ).map { it.copy(text = TextNormalizer.toNfc(it.text)) }

    val IG_PROMPTS: List<WritingPrompt> = listOf(
        // Family & friends
        WritingPrompt("ig_1", PromptTheme.CONNECTION, "Onye n'ezinụlọ gị kpọrọ gị ma ọ bụ jụọ maka gị nke mere gị obi ụtọ?"),
        WritingPrompt("ig_2", PromptTheme.CONNECTION, "Mkparịta ụka gị na enyi gị nke ka na-eme gị ịchị ọchị taa?"),
        WritingPrompt("ig_3", PromptTheme.CONNECTION, "Onye dị gị n'obi nke i chere ịkpọ ma ọ bụ ịga leta n'izu a?"),
        WritingPrompt("ig_4", PromptTheme.CONNECTION, "Ndụmọdụ nne, nna, ma ọ bụ okenye nyere gị nke ka na-enyere gị aka?"),
        WritingPrompt("ig_5", PromptTheme.CONNECTION, "Olee otú i si gosi onye nọ gị nso nlekọta n'izu a?"),
        WritingPrompt("ig_6", PromptTheme.CONNECTION, "Enyi ole na-eme ka obi gị dajụọ mgbe nsogbu dị ọtụtụ?"),
        // Work & hustle
        WritingPrompt("ig_7", PromptTheme.GROWTH, "Olee otú ọrụ ma ọ bụ azụmahịa gị si gaa taa, ọ bụrụgodị obere nzọụkwụ?"),
        WritingPrompt("ig_8", PromptTheme.CLARITY, "Gịnị na-ewepụ ike gị karịa n'ọrụ n'izu a?"),
        WritingPrompt("ig_9", PromptTheme.GRATITUDE, "Onye ọrụ ibe ma ọ bụ onye ahịa ole mesoro gị nke ọma taa?"),
        WritingPrompt("ig_10", PromptTheme.GROWTH, "Gịnị ka ị mụtara site na obere mmejọ mere n'ọrụ?"),
        WritingPrompt("ig_11", PromptTheme.CLARITY, "Ọ bụrụ na ị ga-emecha naanị otu ọrụ echi, nke ole kachasị mkpa?"),
        WritingPrompt("ig_12", PromptTheme.REFLECTION, "Olee otú i si jikwaa ịchọ ego na idobe udo obi gị taa?"),
        // School & learning
        WritingPrompt("ig_13", PromptTheme.GROWTH, "Isiokwu ma ọ bụ nka ole tọrọ gị ụtọ ịmụ n'oge na-adịbeghị anya?"),
        WritingPrompt("ig_14", PromptTheme.REFLECTION, "Gịnị mere ka ọmụmụ ihe sie ike taa, olee otú i si nagide ya?"),
        WritingPrompt("ig_15", PromptTheme.GRATITUDE, "Onye kọwaara gị ihe siri ike nke mere ka o doo gị anya?"),
        WritingPrompt("ig_16", PromptTheme.GROWTH, "Obere àgwà ole ga-eme ka ọgụgụ akwụkwọ gị dị mfe n'ọnwa a?"),
        // Transport & traffic
        WritingPrompt("ig_17", PromptTheme.EVERYDAY_LIFE, "Olee otú njem gị si dị taa? Ì zutere nsogbu okporo ụzọ?"),
        WritingPrompt("ig_18", PromptTheme.EVERYDAY_LIFE, "Gịnị ka ị hụrụ n'ụzọ taa nke ọtụtụ mmadụ anaghị achọpụta?"),
        WritingPrompt("ig_19", PromptTheme.REFLECTION, "Mgbe okporo ụzọ kwụsịrị gị, gịnị ka ị na-eche n'obi gị?"),
        WritingPrompt("ig_20", PromptTheme.GRATITUDE, "Ụbọchị ole n'izu a ka ụzọ meghere nke ọma maka gị?"),
        // Light & fuel stress
        WritingPrompt("ig_21", PromptTheme.EVERYDAY_LIFE, "Olee otú ọkụ na mmanụ si dị taa, olee otú o si metụta atụmatụ gị?"),
        WritingPrompt("ig_22", PromptTheme.EVERYDAY_LIFE, "Mgbe ọkụ lara, gịnị nyeere gị aka ịnọ jụụ?"),
        WritingPrompt("ig_23", PromptTheme.REST, "Ọ bụrụ na ọkụ na ikuku ọma dị n'abalị a, gịnị ka ị ga-anụ ụtọ ya?"),
        WritingPrompt("ig_24", PromptTheme.REFLECTION, "Nsogbu ego ma ọ bụ ụgwọ ole dị gị arọ n'obi n'izu a?"),
        // Food
        WritingPrompt("ig_25", PromptTheme.GRATITUDE, "Nri ole ka i riri taa nke tọrọ gị ezigbo ụtọ?"),
        WritingPrompt("ig_26", PromptTheme.EVERYDAY_LIFE, "Nri ụlọ ole na-agụ gị agụụ ugbu a, onye kachasị esi ya?"),
        WritingPrompt("ig_27", PromptTheme.CREATIVITY, "Ọ bụrụ na i nwere ohere isi ihe ọ bụla ị chọrọ, gịnị ka ị ga-esi?"),
        WritingPrompt("ig_28", PromptTheme.CONNECTION, "Cheta oge nri wetara ọchị na ọṅụ n'etiti gị na ndị gị."),
        // Small joys
        WritingPrompt("ig_29", PromptTheme.GRATITUDE, "Obere ihe ọma ole mere taa nke mere gị ịchị ọchị ntakịrị?"),
        WritingPrompt("ig_30", PromptTheme.EVERYDAY_LIFE, "Egwu, ikuku, ma ọ bụ ihu igwe mgbede ole mere gị obi jụụ n'izu a?"),
        WritingPrompt("ig_31", PromptTheme.GRATITUDE, "Gịnị gara nke ọma taa nke gaara abụ nsogbu?"),
        WritingPrompt("ig_32", PromptTheme.CREATIVITY, "Kọwaa otu ebe n'ógbè gị ebe obi na-eru gị ala."),
        // Community
        WritingPrompt("ig_33", PromptTheme.CONNECTION, "Olee otú ógbè gị si dị taa? Ì hụrụ obiọma sitere n'aka onye agbata obi?"),
        WritingPrompt("ig_34", PromptTheme.EVERYDAY_LIFE, "Gịnị mere n'ahịa ma ọ bụ n'okporo ụzọ taa nke mere gị ịchị ọchị?"),
        WritingPrompt("ig_35", PromptTheme.CONNECTION, "Olee otú i si nyere ndị nọ gị gburugburu aka n'ụzọ dị nta?"),
        // Goals & rest
        WritingPrompt("ig_36", PromptTheme.CLARITY, "Nkwa nta ole ị ga-ebu n'obi baa n'izu na-abịa?"),
        WritingPrompt("ig_37", PromptTheme.GROWTH, "Lee azụ ọnwa isii gara aga. Nsogbu ole ka ị gabigalarị?"),
        WritingPrompt("ig_38", PromptTheme.REST, "Gịnị ka ahụ gị na-arịọ n'abalị a: ụra, mmiri, ma ọ bụ izu ike?"),
        WritingPrompt("ig_39", PromptTheme.REST, "Ọrụ ole ka na-agwụbeghị nke nwere ike ichere ruo echi?"),
        WritingPrompt("ig_40", PromptTheme.REST, "Olee mgbe ikpeazụ ị nọdụrụ ala n'enweghị ọsọ ọ bụla?"),
    ).map { it.copy(text = TextNormalizer.toNfc(it.text)) }

    val HA_PROMPTS: List<WritingPrompt> = listOf(
        // Family & friends
        WritingPrompt("ha_1", PromptTheme.CONNECTION, "Wane a cikin iyalinka ne ya tuntube ka kwanan nan ya sanyaya maka zuciya?"),
        WritingPrompt("ha_2", PromptTheme.CONNECTION, "Wace hira da abokinka ce har yanzu ke sa ka murmushi yau?"),
        WritingPrompt("ha_3", PromptTheme.CONNECTION, "Wa kake son kira ko kai wa ziyara a wannan makon?"),
        WritingPrompt("ha_4", PromptTheme.CONNECTION, "Wace shawara daga iyaye ko dattawa ce har yanzu ke taimaka maka?"),
        WritingPrompt("ha_5", PromptTheme.CONNECTION, "Ta yaya ka nuna kulawa ga wani kusa da kai a wannan makon?"),
        WritingPrompt("ha_6", PromptTheme.CONNECTION, "Wane aboki ne ke kwantar maka da hankali lokacin da al'amura suka yi yawa?"),
        // Work & hustle
        WritingPrompt("ha_7", PromptTheme.GROWTH, "Yaya aikinka ko kasuwancinka ya kasance yau, ko da ɗan ƙaramin ci gaba ne?"),
        WritingPrompt("ha_8", PromptTheme.CLARITY, "Me ya fi ja maka ƙarfi a wurin aiki wannan makon?"),
        WritingPrompt("ha_9", PromptTheme.GRATITUDE, "Wane abokin aiki ko abokin ciniki ne ya kyautata maka yau?"),
        WritingPrompt("ha_10", PromptTheme.GROWTH, "Wane darasi ka koya daga wani kuskure da ya faru a aiki kwanan nan?"),
        WritingPrompt("ha_11", PromptTheme.CLARITY, "In za ka iya kammala aiki ɗaya kacal gobe, wanne ne ya fi muhimmanci?"),
        WritingPrompt("ha_12", PromptTheme.REFLECTION, "Yaya ka daidaita neman kuɗi da kwanciyar hankali yau?"),
        // School & learning
        WritingPrompt("ha_13", PromptTheme.GROWTH, "Wane darasi ko fasaha ce ta birge ka kwanan nan?"),
        WritingPrompt("ha_14", PromptTheme.REFLECTION, "Me ya sa karatu ya yi maka wahala yau, kuma ta yaya ka jure?"),
        WritingPrompt("ha_15", PromptTheme.GRATITUDE, "Wa ya yi maka bayani mai kyau har wani abu mai wuya ya shige maka?"),
        WritingPrompt("ha_16", PromptTheme.GROWTH, "Wace ƙaramar dabi'a ce za ta sauƙaƙa maka karatu wannan watan?"),
        // Transport & traffic
        WritingPrompt("ha_17", PromptTheme.EVERYDAY_LIFE, "Yaya tafiya ta kasance yau? Ka gamu da cunkoso ko labari a hanya?"),
        WritingPrompt("ha_18", PromptTheme.EVERYDAY_LIFE, "Me ka lura da shi a hanya yau da mutane da yawa ba sa gani?"),
        WritingPrompt("ha_19", PromptTheme.REFLECTION, "Sa'ad da mota ta tsaya a hanya, me ka yi ta tunani a kai?"),
        WritingPrompt("ha_20", PromptTheme.GRATITUDE, "Wace rana a makon nan ce hanya ta buɗe maka ba tare da wahala ba?"),
        // Light & fuel stress
        WritingPrompt("ha_21", PromptTheme.EVERYDAY_LIFE, "Yaya halin wuta da mai ya kasance yau, kuma yaya ya shafi shirinka?"),
        WritingPrompt("ha_22", PromptTheme.EVERYDAY_LIFE, "Sa'ad da aka ɗauke wuta, me ya taimaka maka ka kwantar da hankali?"),
        WritingPrompt("ha_23", PromptTheme.REST, "Idan wuta da iska mai sanyi suka tsaya daren nan, me za ka ji daɗinsa?"),
        WritingPrompt("ha_24", PromptTheme.REFLECTION, "Wace wahala ko ɗawainiya ce ta yi maka nauyi a wannan makon?"),
        // Food
        WritingPrompt("ha_25", PromptTheme.GRATITUDE, "Wane abinci ka ci yau da ya yi maka daɗi sosai?"),
        WritingPrompt("ha_26", PromptTheme.EVERYDAY_LIFE, "Wane abincin gida kake sha'awa yanzu, kuma wa ya fi iya dafa shi?"),
        WritingPrompt("ha_27", PromptTheme.CREATIVITY, "Idan kana da cikakken lokaci don dafa duk abin da kake so, me za ka dafa?"),
        WritingPrompt("ha_28", PromptTheme.CONNECTION, "Tuno wani lokaci da abinci ya kawo dariya tsakaninka da mutanenka."),
        // Small joys
        WritingPrompt("ha_29", PromptTheme.GRATITUDE, "Wane ƙaramin abu mai daɗi ya faru yau da ya sa ka murmushi?"),
        WritingPrompt("ha_30", PromptTheme.EVERYDAY_LIFE, "Wace waƙa, iska, ko sararin samaniya da yamma ce ta sanyaya maka rai?"),
        WritingPrompt("ha_31", PromptTheme.GRATITUDE, "Me ya tafi lafiya yau wanda da ya iya zama damuwa?"),
        WritingPrompt("ha_32", PromptTheme.CREATIVITY, "Bayyana wani wuri a unguwarku inda kake samun nutsuwa."),
        // Community
        WritingPrompt("ha_33", PromptTheme.CONNECTION, "Yaya unguwarku ta kasance yau? Akwai wani maƙwabci da ya yi maka kirki?"),
        WritingPrompt("ha_34", PromptTheme.EVERYDAY_LIFE, "Me ya faru a kasuwa ko kan hanya yau da ya ba ka dariya?"),
        WritingPrompt("ha_35", PromptTheme.CONNECTION, "Ta yaya ka yi wani ƙaramin alheri ga jama'arka wannan watan?"),
        // Goals & rest
        WritingPrompt("ha_36", PromptTheme.CLARITY, "Wane ƙaramin alƙawari ga kanka kake son ɗauka zuwa mako mai zuwa?"),
        WritingPrompt("ha_37", PromptTheme.GROWTH, "Dubi watanni shida da suka wuce. Wace wahala ka riga ka wuce?"),
        WritingPrompt("ha_38", PromptTheme.REST, "Me jikinka ke buƙata daren nan: barci, ruwa, ko natsuwa?"),
        WritingPrompt("ha_39", PromptTheme.REST, "Wane aiki ne da ba a gama ba zai iya jira har gobe ba tare da matsala ba?"),
        WritingPrompt("ha_40", PromptTheme.REST, "Yaushe ne na ƙarshe ka zauna lafiya ba tare da gaggawa ba?"),
    ).map { it.copy(text = TextNormalizer.toNfc(it.text)) }

    fun promptsFor(language: AppLanguage): List<WritingPrompt> =
        when (LanguageManager.resolveEffectiveLanguage(language)) {
            AppLanguage.PCM -> PCM_PROMPTS
            AppLanguage.YO -> YO_PROMPTS
            AppLanguage.IG -> IG_PROMPTS
            AppLanguage.HA -> HA_PROMPTS
            AppLanguage.EN, AppLanguage.SYSTEM -> WritingPrompts.ALL
        }

    fun builtInTemplatesFor(language: AppLanguage): List<BuiltInTemplate> =
        when (LanguageManager.resolveEffectiveLanguage(language)) {
            AppLanguage.PCM -> listOf(
                BuiltInTemplate(
                    id = "builtin_gratitude",
                    name = "Thankful mind",
                    body = "Three tins wey I dey grateful for today:\n1. \n2. \n3. \n\nOne person wey sweet my mind:\n",
                ),
            BuiltInTemplate(
                id = "builtin_daily_review",
                name = "How today go",
                body = "Best part of today:\n\nWetin stress me:\n\nWetin I learn:\n\nOne main focus for tomorrow:\n",
            ),
            BuiltInTemplate(
                id = "builtin_weekly_review",
                name = "Weekly recap",
                body = "Wins from dis week:\n\nMoments wey I wan remember:\n\nWetin chop my energy:\n\nWetin I wan more of next week:\n",
            ),
            BuiltInTemplate(
                id = "builtin_tough_day",
                name = "Hard day",
                body = "Wetin happen:\n\nHow my body and mind dey feel:\n\nWetin dey my hand:\n\nOne soft tin I fit do for myself tonight:\n",
            ),
            BuiltInTemplate(
                id = "builtin_ideas",
                name = "Ideas",
                body = "Wetin flash my mind:\n\nWhy e sweet me:\n\nFirst small step to try am:\n",
            ),
        )
        AppLanguage.YO -> listOf(
            BuiltInTemplate(
                id = "builtin_gratitude",
                name = "Ọpẹ́",
                body = "Nǹkan mẹ́ta tí mo dúpẹ́ fún òní:\n1. \n2. \n3. \n\nẸnì kan tó mú inú mi dùn:\n",
            ),
            BuiltInTemplate(
                id = "builtin_daily_review",
                name = "Àyẹ̀wò ojoojúmọ́",
                body = "Ohun tó dára jù lónìí:\n\nOhun tó ṣòro:\n\nOhun tí mo kọ́:\n\nOhun kan fún ọ̀la:\n",
            ),
            BuiltInTemplate(
                id = "builtin_weekly_review",
                name = "Àyẹ̀wò ọ̀sẹ̀",
                body = "Àṣeyọrí ọ̀sẹ̀ yìí:\n\nÌgbà tó yẹ kí n rántí:\n\nOhun tó gba agbára mi:\n\nOhun tí mo fẹ́ pọ̀ sí i lọ́sẹ̀ tó ń bọ̀:\n",
            ),
            BuiltInTemplate(
                id = "builtin_tough_day",
                name = "Ọjọ́ tó le",
                body = "Ohun tó ṣẹlẹ̀:\n\nBí ọkàn mi ṣe rí báyìí:\n\nOhun tó wà ní ọwọ́ mi:\n\nOhun rere kan fún ara mi lálẹ́ yìí:\n",
            ),
            BuiltInTemplate(
                id = "builtin_ideas",
                name = "Èrò tuntun",
                body = "Èrò tó wá sí ọkàn mi:\n\nÌdí tó fi dùn mọ́ mi:\n\nÌgbésẹ̀ àkọ́kọ́ kékeré:\n",
            ),
        )
        AppLanguage.IG -> listOf(
            BuiltInTemplate(
                id = "builtin_gratitude",
                name = "Ekele",
                body = "Ihe atọ m nwere obi ekele maka ha taa:\n1. \n2. \n3. \n\nOtu onye mere ka obi dị m ụtọ:\n",
            ),
            BuiltInTemplate(
                id = "builtin_daily_review",
                name = "Nyocha taa",
                body = "Ihe kachasị mma taa:\n\nIhe siri ike:\n\nIhe m mụtara:\n\nOtu ihe m ga-elekwasị anya echi:\n",
            ),
            BuiltInTemplate(
                id = "builtin_weekly_review",
                name = "Nyocha izu",
                body = "Mmeri nke izu a:\n\nOge kwesịrị icheta:\n\nIhe wepụrụ ike m:\n\nIhe m chọrọ n'izu na-abịa:\n",
            ),
            BuiltInTemplate(
                id = "builtin_tough_day",
                name = "Ụbọchị siri ike",
                body = "Ihe mere:\n\nOtú obi dị m ugbu a:\n\nIhe dị n'aka m:\n\nOtu ihe ọma m ga-emere onwe m n'abalị a:\n",
            ),
            BuiltInTemplate(
                id = "builtin_ideas",
                name = "Echiche",
                body = "Echiche batara m n'obi:\n\nIhe mere o ji adọrọ mmasị:\n\nObere nzọụkwụ mbụ:\n",
            ),
        )
        AppLanguage.HA -> listOf(
            BuiltInTemplate(
                id = "builtin_gratitude",
                name = "Godiya",
                body = "Abubuwa uku da nake godiya dominsu yau:\n1. \n2. \n3. \n\nMutum ɗaya da ya faranta mini rai:\n",
            ),
            BuiltInTemplate(
                id = "builtin_daily_review",
                name = "Binciken yini",
                body = "Abin da ya fi kyau yau:\n\nAbin da ya bani wahala:\n\nAbin da na koya:\n\nAbu ɗaya da zan maida hankali a kai gobe:\n",
            ),
            BuiltInTemplate(
                id = "builtin_weekly_review",
                name = "Binciken mako",
                body = "Nasarorin wannan makon:\n\nLokutan da ya dace in tuna:\n\nAbin da ya ja mini ƙarfi:\n\nAbin da nake son ƙarawa mako mai zuwa:\n",
            ),
            BuiltInTemplate(
                id = "builtin_tough_day",
                name = "Rana mai wahala",
                body = "Abin da ya faru:\n\nYadda zuciyata ke ji yanzu:\n\nAbin da ke hannuna:\n\nAbu mai kyau guda ɗaya da zan yi wa kaina daren nan:\n",
            ),
            BuiltInTemplate(
                id = "builtin_ideas",
                name = "Ra'ayoyi",
                body = "Tunanin da ya zo min:\n\nDalilin da ya sa ya birge ni:\n\nƘaramin matakin farko:\n",
            ),
        )
        AppLanguage.EN, AppLanguage.SYSTEM -> BuiltInTemplates.ALL
    }.map { it.copy(name = TextNormalizer.toNfc(it.name), body = TextNormalizer.toNfc(it.body)) }
}
